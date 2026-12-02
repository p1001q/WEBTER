#!/usr/bin/env bash
set -euo pipefail
umask 077

[[ ${1:-} =~ ^sha256:[a-f0-9]{64}$ ]] || { echo "Invalid image digest" >&2; exit 1; }
[[ -f /opt/webter/.bootstrap-complete ]] || { echo "Bootstrap is not complete" >&2; exit 1; }
mountpoint -q /srv/webter/data || { echo "Data EBS is not mounted" >&2; exit 1; }
exec 9>/run/webter-operation.lock
flock -w 600 9 || { echo "Another deployment/backup is running" >&2; exit 1; }

# Terraform이 쓴 비밀이 아닌 설정만 source한다. SSM 값은 셸 코드로 실행하지 않는다.
source /opt/webter/stack.env
config=/srv/webter/data/config
mkdir -p "$config"
chmod 700 "$config"
staging=$(mktemp -d "$config/.deploy.XXXXXX")
migration_source_container=
cleanup() {
  if [[ -n "$migration_source_container" ]]; then
    docker rm "$migration_source_container" >/dev/null || true
  fi
  rm -rf "$staging"
}
trap cleanup EXIT

aws ssm get-parameter --region "$AWS_REGION" --name "$RUNTIME_ENV_NAME" \
  --with-decryption --query Parameter.Value --output text > "$staging/runtime.env"

python3 - "$staging/runtime.env" "$config/runtime.env" "$staging/app.env" <<'PY'
import os, pathlib, re, subprocess, sys

def parse(path):
    values = {}
    for line in path.read_text().splitlines():
        if not line.strip() or line.lstrip().startswith('#'):
            continue
        key, sep, value = line.partition('=')
        if not sep or not re.fullmatch(r'[A-Z_][A-Z0-9_]*', key) or key in values:
            raise SystemExit('Invalid or duplicate runtime environment key')
        values[key] = value
    return values

new = parse(pathlib.Path(sys.argv[1]))
if not new.get('WEB_RISK_API_KEY', '').strip():
    raise SystemExit('WEB_RISK_API_KEY is required for URL security checks; current release preserved')
protected = ('PG_ADMIN_PASSWORD', 'PG_APP_PASSWORD', 'REDIS_PASSWORD')
hmac_key = 'SERVICE_EVENT_IP_HMAC_KEY'
required_secrets = (*protected, hmac_key)
for key in required_secrets:
    if not re.fullmatch(r'[a-f0-9]{64}', new.get(key, '')):
        raise SystemExit(f'{key} must contain exactly 64 lowercase hex characters')
if len({new[key] for key in required_secrets}) != len(required_secrets):
    raise SystemExit('Use different values for database, Redis and IP HMAC secrets')
previous = pathlib.Path(sys.argv[2])
if previous.exists():
    old = parse(previous)
    if any(old.get(key) != new[key] for key in protected):
        raise SystemExit('Database/Redis password rotation requires a separate maintenance procedure')
    if old.get(hmac_key) and old[hmac_key] != new[hmac_key]:
        raise SystemExit('IP HMAC key rotation requires a separate maintenance procedure')

# 미리 서명한 URL은 잘못된 키로도 만들어진다. 앱 교체 전에 실제 AWS 인증을 확인한다.
if new.get('IMAGE_BUCKET'):
    access_key = new.get('IMAGE_S3_ACCESS_KEY', '')
    secret_key = new.get('IMAGE_S3_SECRET_KEY', '')
    if bool(access_key) != bool(secret_key):
        raise SystemExit('Set IMAGE_S3_ACCESS_KEY and IMAGE_S3_SECRET_KEY together')
    if access_key and not new.get('IMAGE_S3_ENDPOINT'):
        if any(value != value.strip() or value.startswith(('"', "'")) for value in (access_key, secret_key)):
            raise SystemExit('Image credentials must not contain surrounding whitespace or quotes')
        env = os.environ.copy()
        for key in ('AWS_PROFILE', 'AWS_DEFAULT_PROFILE', 'AWS_SESSION_TOKEN', 'AWS_SECURITY_TOKEN'):
            env.pop(key, None)
        env.update(AWS_ACCESS_KEY_ID=access_key, AWS_SECRET_ACCESS_KEY=secret_key,
                   AWS_EC2_METADATA_DISABLED='true', AWS_MAX_ATTEMPTS='2')
        try:
            result = subprocess.run(
                ['aws', 'sts', 'get-caller-identity', '--region', new.get('IMAGE_REGION', 'ap-northeast-2'),
                 '--output', 'json', '--no-cli-pager'],
                env=env, capture_output=True, timeout=20,
            )
        except (OSError, subprocess.TimeoutExpired):
            raise SystemExit('Image credential verification could not complete; current release preserved')
        if result.returncode:
            raise SystemExit('Image credentials failed AWS authentication; current release preserved')
pathlib.Path(sys.argv[3]).write_text(''.join(f'{k}={v}\n' for k, v in new.items() if k not in protected))
PY

image="$ECR_REPOSITORY_URL@$1"
registry="${ECR_REPOSITORY_URL%%/*}"
aws ecr get-login-password --region "$AWS_REGION" | docker login --username AWS --password-stdin "$registry"
docker pull "$image"

# 이번 배포 digest에 들어 있는 SQL을 꺼낸다. 앱 컨테이너는 실행하지 않는다.
migration_source_container=$(docker create --network none "$image")
docker cp "$migration_source_container:/app/app.jar" "$staging/app.jar"
docker rm "$migration_source_container" >/dev/null
migration_source_container=
python3 - "$staging/app.jar" "$staging/migrations" <<'PY'
import os
import sys
from pathlib import Path, PurePosixPath
from zipfile import ZipFile

prefix = "BOOT-INF/classes/db/migration/"
output = Path(sys.argv[2])
# Flyway 컨테이너가 읽을 수 있게 한다. 바깥 staging 디렉터리는 root 전용이다.
os.umask(0o022)
with ZipFile(sys.argv[1]) as jar:
    migrations = [
        name for name in jar.namelist()
        if name.startswith(prefix) and name.endswith((".sql", ".sql.conf"))
    ]
    if not any(name.endswith(".sql") for name in migrations):
        raise SystemExit("No SQL migrations in the application image")
    for name in migrations:
        relative = PurePosixPath(name.removeprefix(prefix))
        if relative.is_absolute() or ".." in relative.parts:
            raise SystemExit("Invalid migration path in the application image")
        target = output / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(jar.read(name))
PY
rm "$staging/app.jar"

# 이전 환경과 이미지를 함께 보관한다. DB 스키마를 되돌리는 기능은 아니다.
previous=false
if [[ -f "$config/release.env" ]]; then
  previous=true
  cp "$config/release.env" "$staging/previous-release.env"
  cp "$config/runtime.env" "$staging/previous-runtime.env"
  cp "$config/app.env" "$staging/previous-app.env"
fi
install -m 600 "$staging/runtime.env" "$config/runtime.env"
install -m 600 "$staging/app.env" "$config/app.env"
printf 'APP_IMAGE=%s\n' "$image" > "$config/release.env"

ready() {
  local code
  for _ in $(seq 1 40); do
    code=$(curl --silent --output /dev/null --write-out '%{http_code}' --max-time 3 \
      "http://127.0.0.1:$APP_PORT$APP_HEALTH_PATH") || code=000
    if [[ "$code" =~ ^2[0-9][0-9]$ ]]; then return 0; fi
    sleep 3
  done
  return 1
}

rollback() {
  echo "Deployment failed; restoring the previous application release" >&2
  if [[ "$previous" == true ]]; then
    install -m 600 "$staging/previous-runtime.env" "$config/runtime.env"
    install -m 600 "$staging/previous-app.env" "$config/app.env"
    install -m 600 "$staging/previous-release.env" "$config/release.env"
    /usr/local/sbin/webter-compose up -d --no-deps app proxy && ready || {
      echo "Rollback failed; inspect Docker and journal logs" >&2
      return 1
    }
  else
    /usr/local/sbin/webter-compose stop app || true
    rm -f "$config/release.env"
    echo "No previous application exists; database and credentials were preserved" >&2
  fi
}

# 공개 목록 캐시는 배포의 성공 조건이 아니다. 시작하지 못해도 앱은 DB로 조회한다.
/usr/local/sbin/webter-compose up -d --no-deps cache \
  || echo "Cache Redis did not start; the application will read from the database" >&2

if ! /usr/local/sbin/webter-compose config --quiet \
  || ! /usr/local/sbin/webter-compose up -d --wait --wait-timeout 180 db redis \
  || ! /usr/local/sbin/webter-compose run --rm --no-deps -T \
       --volume "$staging/migrations:/flyway/sql:ro" migrate \
  || ! /usr/local/sbin/webter-compose up -d --no-deps app proxy \
  || ! ready; then
  rollback || true
  exit 1
fi

systemctl start webter.service
echo "Application deployment and local readiness check succeeded: $1"
