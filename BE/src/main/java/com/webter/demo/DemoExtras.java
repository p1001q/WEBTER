package com.webter.demo;

import com.webter.domain.analytics.service.AnalyticsJobs;
import com.webter.domain.notification.entity.NotificationType;
import com.webter.domain.notification.service.NotificationDispatcher;
import com.webter.domain.notification.service.NotificationDispatcher.Event;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;

/**
 * 준비본의 관계·운영 콘텐츠(팀 구성원과 역할, 가입 코드, 컬렉션, 소통터, 문의, 공지, 팔로우, 재배포 요청, 일지)를 저장하고,
 * 본계정에 알림 28종을 원인 사건과 함께 발행한다. 알림은 실제 발행 경로({@link NotificationDispatcher})로 저장한다.
 * {@link DemoSeeder}의 한 트랜잭션 안에서 실행되며 같은 키 맵(회원·서비스·팀)을 쓴다.
 */
final class DemoExtras {

	private final JdbcClient jdbc;
	private final NotificationDispatcher dispatcher;
	private final AnalyticsJobs jobs;
	private final DemoPlan plan;
	private final UUID me;
	private final Map<String, UUID> users;
	private final Map<String, Long> services;
	private final Map<String, Long> teamIds;
	private final Function<Double, Instant> at;
	private final Map<String, Long> posts = new LinkedHashMap<>();
	private final Map<String, Long> collections = new LinkedHashMap<>();
	private final Map<String, Long> notices = new LinkedHashMap<>();
	private final Map<String, Long> inquiries = new LinkedHashMap<>();
	private final SecureRandom random = new SecureRandom();

	DemoExtras(JdbcClient jdbc, NotificationDispatcher dispatcher, AnalyticsJobs jobs, DemoPlan plan, UUID me, Map<String, UUID> users,
			Map<String, Long> services, Map<String, Long> teamIds, Function<Double, Instant> at) {
		this.jdbc = jdbc;
		this.dispatcher = dispatcher;
		this.jobs = jobs;
		this.plan = plan;
		this.me = me;
		this.users = users;
		this.services = services;
		this.teamIds = teamIds;
		this.at = at;
	}

	Map<String, Object> apply() {
		Map<String, Object> out = new LinkedHashMap<>();
		JsonNode rel = plan.relationships;
		JsonNode ops = plan.operations;
		if (rel != null) {
			out.put("팀 구성원 반영", teams(rel));
			out.put("추가 초대", extraInvites(rel));
			out.put("가입 코드", joinCodes(rel));
			out.put("컬렉션 추가", collections(rel));
		}
		out.put("팔로우", follows());
		out.put("재배포 요청", redeploys());
		if (ops != null) {
			out.put("소통터 글", community(ops));
			out.put("문의", inquiries(ops));
			out.put("공지", notices(ops));
			out.put("일지", reflections(ops));
		}
		out.putAll(analytics());
		out.put("본계정 알림 종류", ownerNotifications());
		return out;
	}

	// ---------- 팀 ----------

	private int teams(JsonNode rel) {
		int members = 0;
		for (JsonNode t : rel.path("teams")) {
			String name = t.path("name").asString();
			Long id = teamIds.get(name);
			if (id == null) {
				UUID owner = null;
				for (JsonNode m : t.path("members")) {
					if ("OWNER".equals(m.get(1).asString())) {
						owner = user(m.get(0).asString());
						break;
					}
				}
				id = jdbc.sql("""
						INSERT INTO teams(public_id, name, bio, created_by, created_at, updated_at)
						VALUES (:handle, :name, :bio, :owner, :at, :at) RETURNING team_id
						""").param("handle", t.path("username").asString()).param("name", name)
					.param("bio", name + " 팀").param("owner", owner).param("at", ts(t.path("createdDays").asDouble()))
					.query(Long.class).single();
				teamIds.put(name, id);
			}
			for (JsonNode m : t.path("members")) {
				String key = m.get(0).asString();
				if (!users.containsKey(key)) {
					continue;
				}
				jdbc.sql("""
						INSERT INTO team_members(team_id, user_id, role, joined_at) VALUES (:t, :u, :r, :at)
						ON CONFLICT (team_id, user_id) DO UPDATE SET role = EXCLUDED.role, joined_at = EXCLUDED.joined_at
						""").param("t", id).param("u", user(key)).param("r", m.get(1).asString())
					.param("at", ts(m.get(2).asDouble())).update();
				members++;
			}
		}
		return members;
	}

	private int extraInvites(JsonNode rel) {
		int n = 0;
		for (JsonNode i : rel.path("additionalInvites")) {
			Long team = teamIds.get(i.path("team").asString());
			if (team == null || !users.containsKey(i.path("invitee").asString())) {
				continue;
			}
			double created = i.path("createdDays").asDouble();
			Double expires = i.hasNonNull("expiresDays") ? i.path("expiresDays").asDouble() : created - 7;
			Double responded = i.hasNonNull("respondedDays") ? i.path("respondedDays").asDouble() : null;
			jdbc.sql("""
					INSERT INTO team_invitations(team_id, inviter_id, invitee_id, status, created_at, expires_at, responded_at)
					VALUES (:t, :inviter, :invitee, :status, :at, :exp, :resp)
					""").param("t", team).param("inviter", user(i.path("inviter").asString()))
				.param("invitee", user(i.path("invitee").asString())).param("status", i.path("status").asString())
				.param("at", ts(created)).param("exp", ts(expires)).param("resp", responded == null ? null : ts(responded))
				.update();
			n++;
		}
		return n;
	}

	private int joinCodes(JsonNode rel) {
		int n = 0;
		for (JsonNode c : rel.path("joinCodes")) {
			Long team = teamIds.get(c.path("team").asString());
			if (team == null) {
				continue;
			}
			boolean active = "ACTIVE".equals(c.path("state").asString());
			UUID owner = jdbc.sql("SELECT user_id FROM team_members WHERE team_id = :t AND role = 'OWNER' ORDER BY joined_at LIMIT 1")
				.param("t", team).query(UUID.class).single();
			jdbc.sql("""
					INSERT INTO team_join_codes(team_id, code, created_by, created_at, expires_at, active)
					VALUES (:t, :code, :by, :at, :exp, :active)
					""").param("t", team).param("code", newCode()).param("by", owner).param("at", ts(5.0))
				.param("exp", Timestamp.from(at.apply(-2.0))).param("active", active).update();
			n++;
		}
		return n;
	}

	private String newCode() {
		String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < 8; i++) {
			sb.append(alphabet.charAt(random.nextInt(alphabet.length())));
		}
		return sb.toString();
	}

	// ---------- 컬렉션 ----------

	private int collections(JsonNode rel) {
		int n = 0;
		for (JsonNode c : rel.path("collections")) {
			String key = c.path("key").asString();
			String teamName = c.hasNonNull("team") ? c.path("team").asString() : null;
			UUID owner = user(c.path("owner").asString());
			boolean pub = "PUBLIC".equals(c.path("visibility").asString());
			double days = c.path("createdDays").asDouble();
			if (teamName != null && !teamIds.containsKey(teamName)) {
				continue;
			}
			long id = jdbc.sql("""
					INSERT INTO collections(owner_user_id, owner_team_id, title, summary, description, visibility,
					  first_published_at, created_by, created_at, updated_at)
					VALUES (:user, :team, :title, :summary, :description, :visibility, CAST(:pub AS timestamptz), :creator, :at, :at)
					RETURNING collection_id
					""").param("user", teamName == null ? owner : null).param("team", teamName == null ? null : teamIds.get(teamName))
				.param("title", c.path("title").asString()).param("summary", clip(c.path("description").asString(), 80))
				.param("description", c.path("description").asString())
				.param("visibility", c.path("visibility").asString()).param("creator", owner)
				.param("pub", pub ? ts(days) : null).param("at", ts(days)).query(Long.class).single();
			collections.put(key, id);
			Map<String, Long> nodes = new LinkedHashMap<>();
			int pos = 0;
			for (JsonNode nameNode : c.path("nodes")) {
				String path = nameNode.asString();
				String[] parts = path.split("/");
				Long parent = parts.length > 1 ? nodes.get(parts[0]) : null;
				long node = jdbc.sql("INSERT INTO collection_nodes(collection_id, parent_id, name, position) VALUES (:c, :p, :n, :pos) RETURNING node_id")
					.param("c", id).param("p", parent).param("n", parts[parts.length - 1]).param("pos", pos++)
					.query(Long.class).single();
				nodes.put(parts[parts.length - 1], node);
			}
			int itemPos = 0;
			for (JsonNode s : c.path("items")) {
				Long service = services.get(s.asString());
				if (service == null) {
					continue;
				}
				jdbc.sql("INSERT INTO collection_items(collection_id, service_id, node_id, position) VALUES (:c, :s, NULL, :p)")
					.param("c", id).param("s", service).param("p", itemPos++).update();
			}
			// 공개 컬렉션에는 좋아요·저장이 붙는다
			if (pub) {
				List<String> fans = List.of("a", "b", "c", "d", "l", "n", "r01", "r02", "r03");
				int like = 0;
				for (String f : fans) {
					UUID u = users.get(f);
					if (u == null || u.equals(owner) || like++ >= 4 + (key.length() % 3)) {
						continue;
					}
					jdbc.sql("INSERT INTO collection_likes(collection_id, user_id) VALUES (:c, :u) ON CONFLICT DO NOTHING")
						.param("c", id).param("u", u).update();
				}
				if (!owner.equals(me)) {
					jdbc.sql("INSERT INTO collection_saves(collection_id, user_id) VALUES (:c, :u) ON CONFLICT DO NOTHING")
						.param("c", id).param("u", me).update();
				}
			}
			n++;
		}
		return n;
	}

	// ---------- 팔로우·재배포 ----------

	private int follows() {
		int n = 0;
		// 본계정을 팔로우하는 회원, 본계정이 팔로우하는 회원, 팀 팔로우
		for (String f : List.of("a", "b", "c", "d", "e", "l", "n", "r01", "r05", "hana", "mo", "jun")) {
			n += follow(f, me, null);
		}
		for (String t : List.of("a", "j", "b", "hana", "sena")) {
			n += follow("me", user(t), null);
		}
		for (String f : List.of("a", "c", "n", "r02")) {
			n += follow(f, user("b"), null);
			n += follow(f, user("a"), null);
		}
		for (String team : List.of("콩팀", "산책클럽", "코지랩")) {
			Long id = teamIds.get(team);
			if (id != null) {
				n += follow("me", null, id);
				n += follow("n", null, id);
			}
		}
		return n;
	}

	private int follow(String follower, UUID target, Long teamId) {
		UUID f = "me".equals(follower) ? me : users.get(follower);
		if (f == null || (target != null && target.equals(f))) {
			return 0;
		}
		return jdbc.sql("""
				INSERT INTO user_follows(follower_id, target_user_id, target_team_id, created_at)
				VALUES (:f, :u, :t, :at)
				ON CONFLICT DO NOTHING
				""").param("f", f).param("u", target).param("t", teamId).param("at", ts(3.0 + random.nextInt(40))).update();
	}

	/** 지금 이용할 수 없는 서비스에는 다시 열어 달라는 요청이 남는다. */
	private int redeploys() {
		int n = 0;
		var stopped = jdbc.sql("SELECT service_id FROM services WHERE availability_status = 'UNAVAILABLE' AND visibility_status = 'PUBLIC' ORDER BY service_id")
			.query(Long.class).list();
		int i = 0;
		for (long service : stopped) {
			for (String requester : List.of("a", "c", "r03", "r07")) {
				UUID u = users.get(requester);
				if (u == null) {
					continue;
				}
				n += jdbc.sql("""
						INSERT INTO redeploy_requests(service_id, user_id, stop_cycle, status, created_at, updated_at)
						VALUES (:s, :u, 1, :status, :at, :at) ON CONFLICT DO NOTHING
						""").param("s", service).param("u", u).param("status", i % 3 == 2 ? "CANCELED" : "ACTIVE")
					.param("at", ts(2.0 + i)).update();
				i++;
			}
		}
		return n;
	}

	// ---------- 소통터·문의·공지 ----------

	private int community(JsonNode ops) {
		int n = 0;
		for (JsonNode p : ops.path("community")) {
			n += post(p.path("key").asString(), p.path("owner").asString(), p.path("board").asString(), p.path("title").asString(),
					p.path("body").asString(), p.path("createdDays").asDouble(),
					p.hasNonNull("service") ? p.path("service").asString() : null, p.path("visibility").asString(),
					p.hasNonNull("status") ? p.path("status").asString() : null,
					p.hasNonNull("answer") ? p.path("answer").asString() : null,
					p.hasNonNull("moderationReason") ? p.path("moderationReason").asString() : null);
		}
		// 준비본보다 풍성한 시연을 위해 게시판마다 글·의견·투표·공감을 더한다
		n += post("dev-survey", "a", "DEVELOPER", "다음 달에 키보드만으로 쓰는 모드를 넣어도 될까요?",
				"JSON 정리기에 마우스 없이 쓰는 모드를 넣으려고 해요. 필요한지, 어떤 조건이면 쓸지 의견 부탁드려요.", 8.0, "json",
				"PUBLIC", null, null, null);
		n += post("dev-launch", "j", "DEVELOPER", "회의 정리 서비스 새 버전 알림 신청 받아요",
				"회의 메모를 안건별로 묶는 기능을 열 예정이에요. 알림을 신청하면 열릴 때 알려 드릴게요.", 11.0, "meeting", "PUBLIC",
				null, null, null);
		n += post("user-tip", "c", "USER", "레시피 서비스 쓰다가 알게 된 작은 팁", "재료를 먼저 고르고 시간을 정하면 후보가 훨씬 줄어들어요.", 9.0, "recipe",
				"PUBLIC", null, null, null);
		n += post("user-question", "n", "USER", "산책 코스를 고르는 기준이 궁금해요", "다들 거리를 먼저 보는지, 풍경을 먼저 보는지 궁금합니다.", 12.0,
				"walk", "PUBLIC", null, null, null);
		n += post("sug-folder", "l", "SUGGESTION", "저장한 서비스를 폴더째 공유하고 싶어요", "내 폴더를 링크로 보여 줄 수 있으면 친구에게 추천하기 편할 것 같아요.", 14.0,
				null, "PUBLIC", "PLANNED", "폴더 공유는 컬렉션으로 옮겨 담는 흐름과 함께 반영할 예정입니다.", null);
		n += post("sug-done", "d", "SUGGESTION", "서비스 상세에서 바로 신고할 수 있게 해 주세요", "신고하려면 메뉴를 한참 찾아야 해요.", 30.0, null, "PUBLIC",
				"DONE", "서비스 상세 우측에 신고 버튼을 두었습니다.", null);
		n += post("sug-declined", "r05", "SUGGESTION", "서비스 점수를 숫자로 보여 주세요", "등급보다 숫자가 더 직관적일 것 같아요.", 20.0, null, "PUBLIC", "DECLINED",
				"평가 수가 적은 서비스가 오해받을 수 있어 등급 표시를 유지합니다.", null);
		n += post("sug-received", "r09", "SUGGESTION", "다크 모드를 지원해 주세요", "밤에 쓰기 눈이 부셔요.", 1.0, null, "PUBLIC", "RECEIVED", null, null);
		return n;
	}

	private int post(String key, String owner, String board, String title, String body, double days, String service,
			String visibility, String status, String answer, String reason) {
		UUID author = users.get(owner);
		if (author == null) {
			return 0;
		}
		long id = jdbc.sql("""
				INSERT INTO community_posts(board, author_id, title, body, suggestion_status, official_answer, answered_at, answered_by,
				  visibility_status, hidden_reason, created_at, updated_at)
				VALUES (:board, :author, :title, :body, :status, :answer, :answeredAt, :answeredBy, :visibility, :reason, :at, :at)
				RETURNING post_id
				""").param("board", board).param("author", author).param("title", clip(title, 60)).param("body", body)
			.param("status", status).param("answer", answer).param("answeredAt", answer == null ? null : ts(Math.max(0.1, days - 1)))
			.param("answeredBy", answer == null ? null : user("adm2")).param("visibility", visibility)
			.param("reason", reason).param("at", ts(days)).query(Long.class).single();
		posts.put(key, id);
		if (service != null && services.containsKey(service)) {
			jdbc.sql("INSERT INTO community_post_services(post_id, service_id, attached_by) VALUES (:p, :s, :by) ON CONFLICT DO NOTHING")
				.param("p", id).param("s", services.get(service)).param("by", author).update();
		}
		if (!"PUBLIC".equals(visibility)) {
			return 1;
		}
		List<String> voters = List.of("a", "b", "c", "d", "e", "l", "n", "r01", "r02", "r03", "r04", "r05", "hana", "mo");
		String[] opinions = { "저는 필요해요. 자주 쓰는 기능이라 바로 보이면 좋겠어요.", "조건부로 찬성해요. 처음 보는 사람에게 안내가 있으면 좋겠어요.", "지금 구성도 충분해서 급하진 않아요.",
				"작은 화면에서도 쓸 수 있다면 좋겠어요.", "써 보고 다시 의견 남길게요." };
		int i = 0;
		for (String v : voters) {
			UUID u = users.get(v);
			if (u == null || u.equals(author)) {
				continue;
			}
			if (i < 8) {
				jdbc.sql("INSERT INTO community_empathies(post_id, user_id, created_at) VALUES (:p, :u, :at) ON CONFLICT DO NOTHING")
					.param("p", id).param("u", u).param("at", ts(Math.max(0.05, days - 0.2 * i))).update();
			}
			if ("DEVELOPER".equals(board) && i < 9) {
				String[] choices = { "YES", "YES", "CONDITIONAL", "NO", "YES" };
				jdbc.sql("INSERT INTO community_votes(post_id, user_id, choice, created_at, updated_at) VALUES (:p, :u, :c, :at, :at) ON CONFLICT DO NOTHING")
					.param("p", id).param("u", u).param("c", choices[i % choices.length])
					.param("at", ts(Math.max(0.05, days - 0.3 * i))).update();
			}
			if (i < 5 && !"SUGGESTION".equals(board)) {
				jdbc.sql("INSERT INTO community_opinions(post_id, author_id, content, created_at, updated_at) VALUES (:p, :u, :c, :at, :at) ON CONFLICT DO NOTHING")
					.param("p", id).param("u", u).param("c", opinions[i % opinions.length])
					.param("at", ts(Math.max(0.05, days - 0.4 * i))).update();
			}
			i++;
		}
		if ("DEVELOPER".equals(board) && key.contains("launch")) {
			for (String s : List.of("a", "b", "c", "me")) {
				UUID u = "me".equals(s) ? me : users.get(s);
				if (u != null && !u.equals(author)) {
					jdbc.sql("INSERT INTO community_launch_subscriptions(post_id, user_id) VALUES (:p, :u) ON CONFLICT DO NOTHING")
						.param("p", id).param("u", u).update();
				}
			}
		}
		return 1;
	}

	private int inquiries(JsonNode ops) {
		int n = 0;
		for (JsonNode q : ops.path("inquiries")) {
			UUID author = users.get(q.path("owner").asString());
			if (author == null) {
				continue;
			}
			boolean answered = "ANSWERED".equals(q.path("status").asString());
			boolean appeal = q.path("appeal").asBoolean(false);
			long id = jdbc.sql("""
					INSERT INTO inquiries(author_id, kind, appeal, appeal_account_status, title, body, status, answer, answered_by,
					  answered_at, created_at, updated_at)
					VALUES (:author, :kind, :appeal, :acct, :title, :body, :status, :answer, :by, :answeredAt, :at, :at)
					RETURNING inquiry_id
					""").param("author", author).param("kind", q.path("kind").asString()).param("appeal", appeal)
				.param("acct", appeal ? "REGISTRATION_RESTRICTED" : null).param("title", q.path("title").asString())
				.param("body", q.path("body").asString()).param("status", q.path("status").asString())
				.param("answer", answered ? q.path("answer").asString() : null).param("by", answered ? user("adm2") : null)
				.param("answeredAt", answered ? ts(q.path("answeredDays").asDouble(1)) : null)
				.param("at", ts(q.path("days").asDouble())).query(Long.class).single();
			inquiries.put(q.path("key").asString(), id);
			if (answered) {
				notify(NotificationType.INQUIRY_ANSWER, "inquiry:" + id, author, new Obj("INQUIRY", id, q.path("title").asString()),
						q.path("answeredDays").asDouble(1), 0.5);
			}
			n++;
		}
		// 본계정의 답변 받은 문의 한 건을 더해 INQUIRY_ANSWER 알림과 연결한다
		long mine = jdbc.sql("""
				INSERT INTO inquiries(author_id, kind, title, body, status, answer, answered_by, answered_at, created_at, updated_at)
				VALUES (:me, 'ACCOUNT', '프로필 이미지가 바로 바뀌지 않아요', '프로필 이미지를 바꿨는데 다른 화면에서는 예전 이미지가 보여요.',
				  'ANSWERED', '이미지 캐시 때문에 잠시 예전 이미지가 보일 수 있어요. 새로고침 후에도 같으면 알려 주세요.', :adm, :ans, :at, :at)
				RETURNING inquiry_id
				""").param("me", me).param("adm", user("adm2")).param("ans", ts(6.0)).param("at", ts(7.0)).query(Long.class).single();
		inquiries.put("mine-answered", mine);
		n++;
		return n;
	}

	private int notices(JsonNode ops) {
		int n = 0;
		for (JsonNode x : ops.path("notices")) {
			String mode = x.path("notifyMode").asString();
			long id = jdbc.sql("""
					INSERT INTO notices(kind, title, body, pinned, author_id, notify_mode, notified_at, notified_count, created_at, updated_at)
					VALUES (:kind, :title, :body, :pinned, :author, :mode, :notifiedAt, :count, :at, :at) RETURNING notice_id
					""").param("kind", x.path("kind").asString()).param("title", x.path("title").asString())
				.param("body", x.path("body").asString()).param("pinned", x.path("pinned").asBoolean(false))
				.param("author", user("adm2")).param("mode", mode)
				.param("notifiedAt", "NONE".equals(mode) ? null : ts(x.path("days").asDouble()))
				.param("count", "NONE".equals(mode) ? null : 0).param("at", ts(x.path("days").asDouble()))
				.query(Long.class).single();
			notices.put(x.path("key").asString(), id);
			n++;
		}
		return n;
	}

	// ---------- 일지 ----------

	private int reflections(JsonNode ops) {
		int n = 0;
		for (JsonNode r : ops.path("reflectionCandidates")) {
			if (!"SAVED".equals(r.path("intendedState").asString())) {
				continue;
			}
			String owner = r.path("owner").asString();
			UUID u = "me".equals(owner) ? me : users.get(owner);
			Long service = services.get(r.path("service").asString());
			if (u == null || service == null) {
				continue;
			}
			n += jdbc.sql("""
					INSERT INTO user_reflections(reflection_id, user_id, service_id, service_name, title, body, is_public, revision,
					  created_at, updated_at)
					SELECT :id, :u, s.service_id, s.name, :title, :body, :pub, :rev, :at, :at FROM services s WHERE s.service_id = :service
					""").param("id", UUID.randomUUID()).param("u", u).param("service", service).param("title", r.path("title").asString())
				.param("body", r.path("body").asString()).param("pub", r.path("is_public").asBoolean(false))
				.param("rev", UUID.randomUUID()).param("at", ts(r.path("days").asDouble())).update();
		}
		return n;
	}

	// ---------- 본계정 알림 28종 ----------

	private record Obj(String kind, Long id, String title) {
	}

	private void notify(NotificationType type, String key, UUID recipient, Obj target, double days, double readAfterDays) {
		Event e = Event.of(type, key);
		if (target != null) {
			e = e.target(target.kind(), target.id(), target.title());
		}
		dispatch(e, recipient, days, readAfterDays);
	}

	private void dispatch(Event e, UUID recipient, double days, double readAfterDays) {
		dispatcher.dispatch(e, recipient);
		String dedupe = e.type().name() + ":" + e.eventKey() + ":" + recipient;
		jdbc.sql("UPDATE notifications SET created_at = :at, read_at = :read WHERE dedupe_key = :k")
			.param("at", ts(days)).param("read", readAfterDays < 0 || days < 1 ? null : ts(Math.max(0.01, days - readAfterDays)))
			.param("k", dedupe).update();
	}

	/** 본계정 알림 종류별 원인 사건을 만들고 발행한다. 이미 있는 종류(리뷰·댓글·팀 초대·서비스 조치 등)는 건너뛴다. */
	private int ownerNotifications() {
		var have = new java.util.HashSet<>(jdbc.sql("SELECT DISTINCT notification_type FROM notifications WHERE recipient_id = :me")
			.param("me", me).query(String.class).list());
		Long kong = teamIds.get("콩팀");
		Long walk = teamIds.get("산책클럽");
		long memo = services.getOrDefault("memo", services.values().iterator().next());
		long collection = collections.getOrDefault("owner-picks", collections.values().stream().findFirst().orElse(0L));
		UUID a = user("a");
		UUID b = user("b");
		List<Runnable> steps = new ArrayList<>();
		steps.add(() -> dispatchIf(have, Event.of(NotificationType.TEAM_ROLE_CHANGED, "walk-admin").actor(b).team(walk, "산책클럽")
			.reason("팀 관리자(ADMIN)로 변경되었어요."), 20.0, 18.0));
		steps.add(() -> dispatchIf(have, Event.of(NotificationType.TEAM_REMOVED, "old-lab").actor(a).team(null, "옛 작업실")
			.reason("팀 소유자가 구성원 정리를 하면서 팀에서 빠졌어요."), 30.0, 28.0));
		steps.add(() -> dispatchIf(have, Event.of(NotificationType.TEAM_DELETED, "old-club").team(null, "지난 동아리")
			.reason("마지막 구성원이 없어 팀이 삭제되었어요."), 33.0, 31.0));
		steps.add(() -> dispatchIf(have, Event.of(NotificationType.TEAM_EMPTY_WARNING, "kong-empty").team(kong, "콩팀")
			.reason("서비스와 컬렉션이 없는 상태가 이어져 7일 뒤 자동 삭제될 예정이에요."), 0.4, -1));
		steps.add(() -> dispatchIf(have, Event.of(NotificationType.COLLECTION_HIDDEN, "col-hide").target("COLLECTION", collection, "작은 도구로 정리하는 하루")
			.reason("신고가 접수되어 운영진이 검토하는 동안 임시 비공개했어요."), 9.0, 8.5));
		steps.add(() -> dispatchIf(have, Event.of(NotificationType.COLLECTION_UNHIDDEN, "col-unhide").target("COLLECTION", collection, "작은 도구로 정리하는 하루")
			.reason("검토가 끝나 다시 공개했어요."), 8.0, 7.5));
		steps.add(() -> dispatchIf(have, Event.of(NotificationType.FOLLOWED_MAKER_SERVICE, "follow-new").actor(a).service(services.get("json"))
			, 1.5, -1));
		steps.add(() -> dispatchIf(have, Event.of(NotificationType.COMMUNITY_LAUNCH, "launch-meeting").actor(user("j"))
			.service(services.get("meeting")).target("POST", posts.getOrDefault("dev-launch", 0L), "회의 정리 서비스 새 버전 알림 신청 받아요")
			.reason("신청하신 서비스의 새 버전이 열렸어요."), 3.0, -1));
		steps.add(() -> dispatchIf(have, Event.of(NotificationType.SERVICE_NEWS, "news-version").actor(user("c")).service(services.get("recipe"))
			.target("VERSION", 0L, "v1.2 새로운 기능이 추가됐어요"), 1.2, -1));
		steps.add(() -> dispatchIf(have, Event.of(NotificationType.NEW_FOLLOWER, "follower-new").actor(user("n")), 0.9, -1));
		steps.add(() -> dispatchIf(have, Event.of(NotificationType.REDEPLOY_REQUESTED, "redeploy-ask").actor(user("c")).service(memo)
			, 2.0, -1));
		steps.add(() -> dispatchIf(have, Event.of(NotificationType.REDEPLOY_COMPLETED, "redeploy-done").service(services.get("recipe"))
			, 6.0, 5.5));
		steps.add(() -> dispatchIf(have, Event.of(NotificationType.POST_NEW_OPINION, "opinion-new").actor(user("n"))
			.target("POST", posts.getOrDefault("dev-survey", 0L), "다음 달에 키보드만으로 쓰는 모드를 넣어도 될까요?"), 0.8, -1));
		steps.add(() -> dispatchIf(have, Event.of(NotificationType.SUGGESTION_STATUS, "sug-status")
			.target("SUGGESTION", posts.getOrDefault("sug-folder", 0L), "저장한 서비스를 폴더째 공유하고 싶어요")
			.reason("건의 상태가 ‘반영 예정’으로 바뀌었어요."), 5.0, 4.5));
		steps.add(() -> dispatchIf(have, Event.of(NotificationType.NOTICE_GENERAL, "notice-update")
			.target("NOTICE", notices.getOrDefault("update", 0L), "서비스를 목적별로 묶어 소개해 보세요"), 7.0, 6.5));
		steps.add(() -> dispatchIf(have, Event.of(NotificationType.OPERATION_NOTICE, "notice-maint")
			.target("OPERATION", notices.getOrDefault("maintenance", 0L), "이미지 저장소 정기 점검 안내"), 0.5, -1));
		steps.add(() -> dispatchIf(have, Event.of(NotificationType.ACCOUNT_SECURITY, "login-new")
			.target("ACCOUNT", 0L, "새로운 기기에서 로그인했어요").reason("본인이 아니라면 비밀번호와 연결된 계정 보안을 확인해 주세요."), 4.0, 3.9));
		steps.add(() -> dispatchIf(have, Event.of(NotificationType.INQUIRY_ANSWER, "inquiry-mine")
			.target("INQUIRY", inquiries.getOrDefault("mine-answered", 0L), "프로필 이미지가 바로 바뀌지 않아요"), 6.0, 5.8));
		// 이미 있는 종류가 비어 있으면 서비스 대상 알림을 보충한다
		steps.add(() -> dispatchIf(have, Event.of(NotificationType.REVIEW_CREATED, "rev-extra").actor(a).service(memo), 2.5, -1));
		steps.add(() -> dispatchIf(have, Event.of(NotificationType.COMMENT_CREATED, "cmt-extra").actor(b).service(memo), 2.2, -1));
		steps.add(() -> dispatchIf(have, Event.of(NotificationType.SERVICE_UNHIDDEN, "svc-unhide").service(memo)
			.reason("검토가 끝나 다시 공개했어요."), 10.0, 9.5));
		steps.add(() -> dispatchIf(have, Event.of(NotificationType.REGISTRATION_RESTRICTED, "restrict-demo")
			.target("ACCOUNT", 0L, "서비스 등록 제한 안내").reason("짧은 시간에 서비스를 여러 개 등록해 잠시 등록이 제한됐어요. 제한이 풀린 뒤 다시 등록할 수 있어요."), 40.0, 39.5));
		steps.forEach(Runnable::run);
		return jdbc.sql("SELECT count(DISTINCT notification_type) FROM notifications WHERE recipient_id = :me")
			.param("me", me).query(Integer.class).single();
	}

	private void dispatchIf(java.util.Set<String> have, Event e, double days, double readAfter) {
		if (have.contains(e.type().name())) {
			return;
		}
		dispatch(e, me, days, readAfter);
	}

	// ---------- 분석 ----------

	private static final java.time.ZoneId KST = java.time.ZoneId.of("Asia/Seoul");
	private static final String[] SOURCES = { "search", "home", "trending", "popular", "latest", "collection", "profile", "similar",
			"saved", "direct" };

	private final Map<String, Boolean> viewedSession = new java.util.HashMap<>();
	private final java.util.Set<String> launchedSession = new java.util.HashSet<>();
	private final Map<String, Long> campaignIds = new LinkedHashMap<>();
	private final java.util.Set<UUID> consenting = new java.util.LinkedHashSet<>();
	private int analyticsRows;

	/**
	 * 본계정의 서비스·컬렉션·프로필 분석을 채운다. 준비본 분석 원본(공식 이벤트와 동의 기반 상세 이벤트, 컬렉션 이동, 캠페인,
	 * 수집 커버리지)을 먼저 넣고, 본계정의 나머지 개인 서비스에는 같은 규칙으로 최근 한 달 넘는 기간의 증가 추세 데이터를 더한다.
	 * 집계는 실제 집계기({@link AnalyticsJobs})로 원본에서 다시 계산한다.
	 */
	private Map<String, Object> analytics() {
		Map<String, Object> out = new LinkedHashMap<>();
		JsonNode ledger = plan.ledger;
		if (ledger == null) {
			return out;
		}
		// 원본을 새로 만드는 대상은 기존 조회·이용하기 분포를 지우고 다시 만든다(이중 생성 방지)
		List<String> replaced = new ArrayList<>();
		ledger.path("replaceLegacyEventTargets").forEach(k -> replaced.add(k.asString()));
		List<Long> synth = new ArrayList<>();
		for (var key : services.keySet()) {
			if (!replaced.contains(key) && key.startsWith("me-") || List.of("weather", "lunch", "diary").contains(key)) {
				synth.add(services.get(key));
				replaced.add(key);
			}
		}
		for (String key : replaced) {
			if (services.containsKey(key)) {
				jdbc.sql("DELETE FROM service_events WHERE service_id = :s").param("s", services.get(key)).update();
			}
		}
		// 동의 이력
		for (JsonNode c : ledger.path("consentLog")) {
			UUID u = users.get(c.path("user").asString());
			if (u == null) {
				continue;
			}
			jdbc.sql("INSERT INTO analytics_consent_log(user_id, action, created_at) VALUES (:u, :a, :at)").param("u", u)
				.param("a", c.path("action").asString())
				.param("at", Timestamp.from(java.time.OffsetDateTime.parse(c.path("occurredAt").asString()).toInstant())).update();
			if ("GRANT".equals(c.path("action").asString())) {
				consenting.add(u);
			}
			else {
				consenting.remove(u);
			}
		}
		for (String extra : List.of("r06", "r07", "r08", "r09", "r10", "r11", "r13", "r14", "r15", "r16", "r17", "r18")) {
			UUID u = users.get(extra);
			if (u != null && consenting.add(u)) {
				jdbc.sql("INSERT INTO analytics_consent_log(user_id, action, created_at) VALUES (:u, 'GRANT', :at)").param("u", u)
					.param("at", ts(60.0)).update();
			}
		}
		// 캠페인과 단축 링크·QR
		for (JsonNode c : ledger.path("campaigns")) {
			boolean serviceTarget = "SERVICE".equals(c.path("targetType").asString());
			Long target = serviceTarget ? services.get(c.path("target").asString()) : collections.get(c.path("target").asString());
			UUID owner = users.get(c.path("owner").asString());
			if (target == null || owner == null) {
				continue;
			}
			boolean active = "ACTIVE".equals(c.path("status").asString());
			Double ends = c.hasNonNull("endsDays") ? c.path("endsDays").asDouble() : null;
			long id = jdbc.sql("""
					INSERT INTO campaigns(owner_user_id, service_id, collection_id, name, channel, status, ends_at, ended_at, created_at, updated_at)
					VALUES (:owner, :service, :collection, :name, :channel, :status, :ends, :ended, :at, :at) RETURNING campaign_id
					""").param("owner", owner).param("service", serviceTarget ? target : null)
				.param("collection", serviceTarget ? null : target).param("name", c.path("name").asString())
				.param("channel", c.path("channel").asString()).param("status", active ? "ACTIVE" : "INACTIVE")
				.param("ends", ends == null ? null : ts(ends)).param("ended", active ? null : ts(ends == null ? 1.0 : ends))
				.param("at", ts(c.path("createdDays").asDouble())).query(Long.class).single();
			campaignIds.put(c.path("key").asString(), id);
			for (String kind : List.of("CAMPAIGN_LINK", "CAMPAIGN_QR")) {
				jdbc.sql("""
						INSERT INTO short_links(code, kind, campaign_id, status, created_at, updated_at)
						VALUES (:code, :kind, :c, :status, :at, :at)
						""").param("code", newCode().toLowerCase()).param("kind", kind).param("c", id)
					.param("status", active ? "ACTIVE" : "INACTIVE").param("at", ts(c.path("createdDays").asDouble())).update();
			}
		}
		// 준비본 분석 원본
		List<JsonNode> events = new ArrayList<>();
		ledger.path("events").forEach(events::add);
		events.sort(java.util.Comparator.comparing(e -> e.path("occurredAt").asString()));
		int official = 0;
		int detail = 0;
		int clicks = 0;
		for (JsonNode e : events) {
			switch (e.path("stream").asString()) {
				case "official" -> {
					official += ledgerOfficial(e);
				}
				case "analytics" -> {
					detail += ledgerDetail(e);
				}
				case "collection-click" -> {
					clicks += ledgerClick(e);
				}
				default -> {
				}
			}
		}
		// 본계정의 나머지 개인 서비스: 합성 분석
		int synthRows = 0;
		for (long service : synth) {
			synthRows += synthetic(service);
		}
		// 수집 커버리지: 준비본 날짜별 상태를 따르고, 집계가 끝난 날짜는 실제 집계기로 원본에서 다시 계산한다
		int covered = 0;
		int aggregated = 0;
		for (JsonNode d : ledger.path("coverage")) {
			if (!d.path("coverageRow").asBoolean(false)) {
				continue;
			}
			java.time.LocalDate day = java.time.LocalDate.parse(d.path("day").asString());
			jdbc.sql("INSERT INTO analytics_coverage_days(day, first_ingest_at) VALUES (:d, :at) ON CONFLICT DO NOTHING")
				.param("d", java.sql.Date.valueOf(day)).param("at", Timestamp.from(day.atStartOfDay(KST).toInstant())).update();
			covered++;
			if (d.path("aggregated").asBoolean(false)) {
				jobs.aggregateDay(day);
				aggregated++;
			}
		}
		out.put("분석 공식 이벤트(원본)", official);
		out.put("분석 상세 이벤트(원본)", detail);
		out.put("컬렉션 이동(원본)", clicks);
		out.put("분석 합성 행(본계정 서비스)", synthRows);
		out.put("수집 커버리지 날짜", covered);
		out.put("집계 완료 날짜", aggregated);
		return out;
	}

	private Instant instant(JsonNode e) {
		return java.time.OffsetDateTime.parse(e.path("occurredAt").asString()).toInstant();
	}

	private UUID actorOf(JsonNode e) {
		String a = e.hasNonNull("actor") ? e.path("actor").asString() : null;
		return a == null ? null : users.get(a);
	}

	private String visitor(String seed) {
		return UUID.nameUUIDFromBytes(("visitor:" + seed).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
	}

	/** 공식 VIEW·LAUNCH를 service_events에 한 번 기록하고, 동의한 유효 이벤트만 상세 연결(contexts)을 만든다. */
	private int ledgerOfficial(JsonNode e) {
		Long service = services.get(e.path("target").asString());
		if (service == null) {
			return 0;
		}
		UUID actor = actorOf(e);
		boolean excluded = e.path("excluded").asBoolean(false);
		return officialEvent(service, e.path("metric").asString(), instant(e), actor, e.path("session").asString(),
			e.path("source").asString("search"), e.path("consent").asBoolean(false) && !excluded && actor != null, excluded,
			excluded ? e.path("exclusionReason").asString("SELF") : null);
	}

	private int officialEvent(long service, String type, Instant at, UUID actor, String session, String source, boolean withContext,
			boolean excluded, String reason) {
		String actorKey = actor == null ? "ip:demo-" + Math.abs((session + at).hashCode()) : "user:" + actor;
		long eventId = jdbc.sql("""
				INSERT INTO service_events(service_id, user_id, actor_key, ip_key, event_type, is_counted, excluded_reason, occurred_at)
				VALUES (:s, :u, :a, :ip, :t, :counted, :reason, :at) RETURNING service_event_id
				""").param("s", service).param("u", actor).param("a", actorKey).param("ip", "demo-" + Math.abs(actorKey.hashCode()))
			.param("t", type).param("counted", !excluded).param("reason", excluded ? (reason == null ? "SELF" : reason) : null)
			.param("at", Timestamp.from(at)).query(Long.class).single();
		analyticsRows++;
		if (!withContext) {
			return 1;
		}
		boolean launch = "LAUNCH".equals(type);
		boolean prior = viewedSession.containsKey(session + ":" + service);
		boolean first = launch && launchedSession.add(session + ":" + service);
		if (!launch) {
			viewedSession.put(session + ":" + service, true);
		}
		jdbc.sql("""
				INSERT INTO service_event_contexts(service_event_id, service_id, event_type, occurred_at, session_id, visitor_key, user_id,
				  entry_source, click_placement, prior_detail_visit, usage_path, first_valid_in_session)
				VALUES (:id, :s, :t, :at, :session, :visitor, :u, :source, :placement, :prior, :path, :first)
				""").param("id", eventId).param("s", service).param("t", type).param("at", Timestamp.from(at))
			.param("session", session).param("visitor", visitor(actor.toString())).param("u", actor).param("source", source)
			.param("placement", launch ? (prior ? "detail" : "card") : null).param("prior", launch ? prior : null)
			.param("path", launch ? (prior ? "VIA_DETAIL" : "CARD_DIRECT") : null).param("first", first).update();
		return 1;
	}

	private int ledgerDetail(JsonNode e) {
		String type = e.path("targetType").asString();
		String target = e.path("target").asString();
		String targetId = switch (type) {
			case "SERVICE" -> services.get(target) == null ? null : String.valueOf(services.get(target));
			case "COLLECTION" -> collections.get(target) == null ? null : String.valueOf(collections.get(target));
			default -> "me".equals(target) ? me.toString() : users.get(target) == null ? null : users.get(target).toString();
		};
		if (targetId == null) {
			return 0;
		}
		UUID actor = actorOf(e);
		Long campaign = e.hasNonNull("campaign") ? campaignIds.get(e.path("campaign").asString()) : null;
		return detailEvent(UUID.fromString(e.path("key").asString()), e.path("metric").asString(), type, targetId, instant(e), actor,
			e.path("session").asString(), e.path("source").asString("search"), e.path("previousSource").asString("search"),
			e.hasNonNull("durationMs") ? e.path("durationMs").asInt() : null, campaign,
			campaign == null ? null : e.path("campaignPath").asString("link"), e.path("excluded").asBoolean(false),
			e.hasNonNull("exclusionReason") ? e.path("exclusionReason").asString() : null);
	}

	private int detailEvent(UUID id, String metric, String type, String targetId, Instant at, UUID actor, String session, String source,
			String previous, Integer duration, Long campaign, String campaignPath, boolean excluded, String reason) {
		jdbc.sql("""
				INSERT INTO analytics_events(event_id, event_type, target_type, target_id, occurred_at, visitor_key, user_id, session_id,
				  entry_source, previous_source, share_method, duration_ms, excluded, exclusion_reason, campaign_id, campaign_path)
				VALUES (:id, :metric, :type, :target, :at, :visitor, :u, :session, :source, :prev, :share, :duration, :excluded, :reason,
				  :campaign, :path)
				""").param("id", id).param("metric", metric).param("type", type).param("target", targetId)
			.param("at", Timestamp.from(at)).param("visitor", actor == null ? null : visitor(actor.toString())).param("u", actor)
			.param("session", session).param("source", source).param("prev", previous)
			.param("share", "shared_content_viewed".equals(metric) ? (campaignPath == null ? "link" : campaignPath) : null)
			.param("duration", duration).param("excluded", excluded).param("reason", reason).param("campaign", campaign)
			.param("path", campaignPath).update();
		analyticsRows++;
		return 1;
	}

	private int ledgerClick(JsonNode e) {
		Long collection = collections.get(e.path("target").asString());
		Long service = services.get(e.path("service").asString());
		if (collection == null || service == null) {
			return 0;
		}
		UUID actor = actorOf(e);
		boolean excluded = e.path("excluded").asBoolean(false);
		jdbc.sql("""
				INSERT INTO collection_service_clicks(collection_id, service_id, actor_key, counted, exclusion_reason, created_at)
				VALUES (:c, :s, :a, :counted, :reason, :at)
				""").param("c", collection).param("s", service).param("a", actor == null ? "ip:demo" : "user:" + actor)
			.param("counted", !excluded).param("reason", excluded ? "SELF" : null).param("at", Timestamp.from(instant(e))).update();
		return 1;
	}

	/** 본계정 개인 서비스의 합성 분석: 최근 44일, 뒤로 갈수록 조회가 늘고 일부는 이용하기로 이어진다. */
	private int synthetic(long service) {
		var created = jdbc.sql("SELECT created_at FROM services WHERE service_id = :s").param("s", service)
			.query((rs, i) -> rs.getTimestamp(1).toInstant()).single();
		List<UUID> fans = new ArrayList<>(consenting);
		int rows = 0;
		java.util.Random r = new java.util.Random(service * 31);
		for (int day = 44; day >= 1; day--) {
			int n = 3 + (44 - day) / 5 + r.nextInt(6);
			for (int i = 0; i < n; i++) {
				Instant t = at.apply(day + r.nextDouble() * 0.9);
				if (t.isBefore(created.plusSeconds(3600))) {
					continue;
				}
				boolean known = r.nextInt(100) < 55 && !fans.isEmpty();
				UUID actor = known ? fans.get(r.nextInt(fans.size())) : null;
				String session = UUID.randomUUID().toString();
				String source = SOURCES[r.nextInt(SOURCES.length)];
				rows += officialEvent(service, "VIEW", t, actor, session, source, actor != null, false, null);
				if (actor != null) {
					rows += detailEvent(UUID.randomUUID(), "service_impression", "SERVICE", String.valueOf(service), t.minusSeconds(5),
						actor, session, source, source, null, null, null, false, null);
					rows += detailEvent(UUID.randomUUID(), "active_display_time_recorded", "SERVICE", String.valueOf(service),
						t.plusSeconds(30), actor, session, source, source, 8_000 + r.nextInt(80_000), null, null, false, null);
				}
				if (r.nextInt(100) < 28) {
					rows += officialEvent(service, "LAUNCH", t.plusSeconds(40), actor, session, source, actor != null, false, null);
				}
			}
		}
		return rows;
	}

	// ---------- 도우미 ----------

	private UUID user(String key) {
		UUID id = users.get(key);
		if (id == null) {
			throw new IllegalStateException("없는 회원 키입니다: " + key);
		}
		return id;
	}

	private Timestamp ts(double days) {
		return Timestamp.from(at.apply(days));
	}

	private static String clip(String s, int max) {
		return s == null || s.length() <= max ? s : s.substring(0, max);
	}

}
