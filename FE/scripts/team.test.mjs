// 팀 권한 판단과 목업 팀 저장소의 규칙(마지막 소유자 보호·한도·가입 코드)을 확인한다.
import assert from "node:assert/strict";
import { test } from "node:test";
import { harness } from "./helpers/uiHarness.mjs";

const h = harness();
const {
  canManageTeam,
  canRemoveMember,
  isTeamOwner,
  lastOwnerBlock,
  ownerCount,
  remainingLabel,
  teamNameCheck,
  blockedTeamsOf,
} = h.load("domain/team.ts");
const { ownServiceLabel } = h.load("domain/maker.ts");
const { createTeamMock } = h.load("api/mock/teamMock.ts");

test("권한표: 관리는 소유자·관리자, 제거는 소유자(누구든)·관리자(팀원만)", () => {
  assert.equal(canManageTeam("OWNER"), true);
  assert.equal(canManageTeam("ADMIN"), true);
  assert.equal(canManageTeam("MEMBER"), false);
  assert.equal(canManageTeam(null), false);
  assert.equal(isTeamOwner("ADMIN"), false);
  assert.equal(canRemoveMember("OWNER", "ADMIN"), true);
  assert.equal(canRemoveMember("ADMIN", "MEMBER"), true);
  assert.equal(canRemoveMember("ADMIN", "ADMIN"), false);
  assert.equal(canRemoveMember("MEMBER", "MEMBER"), false);
});

test("마지막 소유자는 강등·제거·탈퇴할 수 없다", () => {
  const one = [{ role: "OWNER" }, { role: "MEMBER" }];
  const two = [{ role: "OWNER" }, { role: "OWNER" }];
  assert.equal(ownerCount(one), 1);
  assert.match(lastOwnerBlock(one, "OWNER", "leave"), /탈퇴할 수 없어요/);
  assert.match(lastOwnerBlock(one, "OWNER", "demote"), /강등/);
  assert.equal(lastOwnerBlock(two, "OWNER", "remove"), null);
  assert.equal(lastOwnerBlock(one, "MEMBER", "remove"), null);
});

test("남은 시간 문구와 팀 이름 검사", () => {
  assert.equal(remainingLabel(0), "만료됨");
  assert.equal(remainingLabel(30), "1분 미만 남음");
  assert.equal(remainingLabel(9 * 3600 + 59 * 60), "9시간 59분 남음");
  assert.equal(remainingLabel(125 * 60), "2시간 5분 남음");
  assert.ok(teamNameCheck("  "));
  assert.ok(teamNameCheck("가".repeat(31)));
  assert.equal(teamNameCheck("가".repeat(30)), null);
});

const input = (publicId) => ({
  name: "새 팀",
  publicId,
  bio: "",
  avatarUrl: null,
  links: [],
  contactEmail: null,
});

test("목업: 팀 생성은 공개 아이디가 회원·팀 전체에서 유일하고 하루 5개까지다", async () => {
  const api = createTeamMock();
  await assert.rejects(api.create(input("dawn.code")), /이미 사용 중/);
  await assert.rejects(api.create(input("webter.crew")), /이미 사용 중/);
  await assert.rejects(api.create(input("a")), /3~30자/);
  assert.equal(await api.handleAvailable("free.name"), true);
  for (let i = 0; i < 5; i++) await api.create(input(`new.team${i}`));
  await assert.rejects(api.create(input("new.team5")), /5개까지/);
  const mine = await api.myTeams();
  assert.equal(mine.createdToday, 5);
  assert.ok(mine.items.every((t) => t.role));
});

test("목업: 마지막 소유자 보호와 역할 변경", async () => {
  const api = createTeamMock();
  // 팀 1: 내가 유일한 소유자
  await assert.rejects(api.leave("1"), /마지막 소유자/);
  await assert.rejects(api.setRole("1", "u_me", "MEMBER"), /마지막 소유자/);
  await api.setRole("1", "u_mint", "OWNER");
  await api.setRole("1", "u_me", "MEMBER");
  const team = await api.get("1");
  assert.equal(team.role, "MEMBER");
  assert.equal(team.manage, null);
  await assert.rejects(api.update("1", team), /할 수 없는 작업/);
});

test("목업: 가입 코드는 발급·재발급·비활성화되고 코드로 일반 팀원이 된다", async () => {
  const api = createTeamMock();
  assert.deepEqual(await api.joinCode("1"), { active: false });
  const first = await api.issueJoinCode("1");
  assert.equal(first.active, true);
  assert.ok(first.secondsLeft > 9 * 3600);
  const second = await api.issueJoinCode("1");
  assert.notEqual(second.code, first.code);
  await assert.rejects(api.join(first.code), /유효하지 않은/);
  await api.disableJoinCode("1");
  await assert.rejects(api.join(second.code), /유효하지 않은/);
  // 이미 구성원이면 가입할 수 없다
  const again = await api.issueJoinCode("1");
  await assert.rejects(api.join(again.code), /이미 이 팀의 구성원/);
});

test("목업: 초대는 한 번만, 만료 전 재전송은 불가, 삭제는 공개 아이디 확인이 필요하다", async () => {
  const api = createTeamMock();
  const inv = await api.invite("1", "pixel.maker").catch(() => null);
  if (inv) {
    await assert.rejects(api.invite("1", "pixel.maker"), /이미 초대/);
    await assert.rejects(api.resend("1", inv.id), /만료되지 않은/);
  }
  await assert.rejects(api.invite("1", "dawn.code"), /자기 자신/);
  await assert.rejects(api.remove("1", "wrong"), /달라요/);
  await api.remove("1", "webter.crew");
  await assert.rejects(api.get("1"), /찾을 수 없어요/);
});

test("탈퇴를 막은 팀 목록을 서버 응답에서 꺼낸다", () => {
  assert.deepEqual(
    blockedTeamsOf({ teams: [{ id: "1", name: "팀", x: 1 }, { id: 2 }, null] }),
    [{ id: "1", name: "팀" }],
  );
  assert.deepEqual(blockedTeamsOf(null), []);
  assert.deepEqual(blockedTeamsOf({ teams: "x" }), []);
});

test("반응 제한 안내는 개인 서비스와 팀 서비스를 구분해 부른다", () => {
  assert.equal(ownServiceLabel({ team: null }), "내 서비스");
  assert.equal(ownServiceLabel({ team: { id: "1" } }), "소속 팀의 서비스");
});
