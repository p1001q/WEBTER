package com.webter.demo;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 시연 데이터 준비본(demo-plan.json)을 {@link DemoPlan}으로 읽는다. 준비본의 키 이름은 DemoPlan의 필드와 같다.
 * 저장은 기존 {@link DemoSeeder}가 도메인 규칙(제작자 리뷰·알림 원인·탈퇴 처리 등)에 맞춰 한다.
 */
final class DemoPlanJson {

	private DemoPlanJson() {
	}

	static DemoPlan load(InputStream in) {
		return read(JsonMapper.builder().build().readTree(in));
	}

	/** 배포물에 들어 있는 시연 계획(src/main/resources/demo/plan). 준비본의 서비스 80개와 관계·운영 콘텐츠를 읽는다. */
	static DemoPlan bundled() {
		try (var plan = new org.springframework.core.io.ClassPathResource("demo/plan/demo-plan.json").getInputStream();
				var rel = new org.springframework.core.io.ClassPathResource("demo/plan/relationships.json").getInputStream();
				var ops = new org.springframework.core.io.ClassPathResource("demo/plan/operations-content.json").getInputStream()) {
			DemoPlan result = load(plan, rel, ops);
			try (var ledger = new org.springframework.core.io.ClassPathResource("demo/plan/analytics-ledger.json").getInputStream()) {
				result.ledger = JsonMapper.builder().build().readTree(ledger);
			}
			addOwnerServices(result);
			return result;
		}
		catch (java.io.IOException ex) {
			throw new java.io.UncheckedIOException("시연 계획 파일을 읽지 못했습니다.", ex);
		}
	}

	/** 본계정이 만든 개인 서비스를 더해 성과 분석에 보여 줄 서비스를 충분히 둔다. */
	private static void addOwnerServices(DemoPlan plan) {
		Object[][] defs = {
			{ "me-worklog", "작업 로그 한 장", "하루 작업을 한 장으로 남기는 기록 도구", "TOOLS", "PC", 58.0, "icon-weather" },
			{ "me-bookmark", "책갈피 모아보기", "읽다 만 글을 한곳에 모아 이어 읽어요", "LIFE", "PC,MOBILE", 52.0, "icon-diary" },
			{ "me-goal", "오늘의 한 줄 목표", "아침에 한 줄 적고 저녁에 체크하는 목표 기록", "LIFE", "MOBILE", 47.0, "icon-lunch" },
			{ "me-receipt", "영수증 정리 도우미", "찍어 둔 영수증을 월별로 묶어 보여 줘요", "TOOLS", "PC,MOBILE", 41.0, "icon-weather" },
			{ "me-routine", "아침 루틴 타이머", "아침 준비 순서를 타이머와 함께 따라가요", "LIFE", "PC,MOBILE", 36.0, "icon-diary" } };
		for (Object[] d : defs) {
			DemoPlan.Svc s = plan.service((String) d[0], DemoPlan.ME, (String) d[1], (String) d[2]);
			s.description = "## " + d[1] + "\n" + d[2] + ".\n\n- 가입 없이 바로 써 볼 수 있어요\n- 작은 화면에서도 편하게 쓸 수 있어요\n\n> 시연용으로 준비한 서비스예요.";
			s.cats = List.of((String) d[3]);
			s.devices = List.of(((String) d[4]).split(","));
			s.createdDays = (Double) d[5];
			s.icon = (String) d[6];
			s.tags = List.of("기록", "일상");
			s.version("1.0.0", "첫 공개", "처음 공개했어요.", (Double) d[5] - 1);
			s.ratings(9, 1, 3.0, (Double) d[5] - 2);
		}
	}

	/** 계획 파일과 관계·운영 콘텐츠 파일을 함께 읽는다. */
	static DemoPlan load(InputStream plan, InputStream relationships, InputStream operations) {
		DemoPlan result = load(plan);
		var mapper = JsonMapper.builder().build();
		result.relationships = mapper.readTree(relationships);
		result.operations = mapper.readTree(operations);
		return result;
	}

	static DemoPlan read(JsonNode root) {
		DemoPlan plan = new DemoPlan();
		for (JsonNode n : root.path("members")) {
			DemoPlan.Member m = plan.member(s(n, "key"), s(n, "username"), s(n, "nickname"));
			m.bio = s(n, "bio");
			m.avatar = s(n, "avatar");
			n.path("links").propertyNames().forEach(k -> m.links.put(k, n.path("links").path(k).asString()));
			n.path("interests").forEach(i -> m.interests.add(i.asString()));
			m.role = or(s(n, "role"), "USER");
			m.status = or(s(n, "status"), "ACTIVE");
			m.restriction = s(n, "restriction");
			m.visibility = or(s(n, "visibility"), "PUBLIC");
			m.hiddenReason = s(n, "hiddenReason");
			m.joinedDays = n.path("joinedDays").asDouble(120);
			m.withdraw = n.path("withdraw").asBoolean(false);
		}
		for (JsonNode n : root.path("services")) {
			DemoPlan.Svc s = plan.service(s(n, "key"), s(n, "owner"), s(n, "name"), s(n, "tagline"));
			s.description = s(n, "description");
			s.slug = or(s(n, "slug"), s.key);
			s.github = s(n, "github");
			s.project = or(s(n, "project"), "SIDE");
			s.price = or(s(n, "price"), "FREE");
			s.team = s(n, "team");
			s.devices = list(n.path("devices"));
			s.langs = list(n.path("langs"));
			s.cats = list(n.path("cats"));
			s.tags = list(n.path("tags"));
			s.icon = s(n, "icon");
			s.thumb = s(n, "thumb");
			s.previews = list(n.path("previews"));
			s.ratio = or(s(n, "ratio"), "16:9");
			s.fit = or(s(n, "fit"), "COVER");
			s.guest = n.path("guest").asBoolean(false);
			s.anonReview = n.path("anonReview").asBoolean(false);
			s.anonComment = n.path("anonComment").asBoolean(false);
			s.unavailable = s(n, "unavailable");
			s.visibility = or(s(n, "visibility"), "PUBLIC");
			s.hiddenReason = s(n, "hiddenReason");
			s.createdDays = n.path("createdDays").asDouble(30);
			for (JsonNode v : n.path("versions")) {
				s.version(s(v, "version"), s(v, "title"), s(v, "content"), v.path("days").asDouble());
			}
			for (JsonNode r : n.path("reviews")) {
				DemoPlan.Rev rev = s.review(s(r, "key"), s(r, "author"), s(r, "rate"), s(r, "text"), r.path("days").asDouble());
				rev.anonymous = r.path("anonymous").asBoolean(false);
				rev.guestIp = s(r, "guestIp");
				rev.editedDays = d(r, "editedDays");
				rev.replyAuthor = s(r, "replyAuthor");
				rev.replyText = s(r, "replyText");
				rev.replyDays = r.path("replyDays").asDouble();
				rev.replyEditedDays = d(r, "replyEditedDays");
				r.path("up").forEach(u -> rev.up.add(u.asString()));
				r.path("down").forEach(u -> rev.down.add(u.asString()));
			}
			for (JsonNode c : n.path("comments")) {
				s.comments.add(comment(c));
			}
			for (JsonNode r : n.path("ratings")) {
				s.ratings(r.path("up").asInt(), r.path("down").asInt(), r.path("fromDays").asDouble(), r.path("toDays").asDouble());
			}
			burst(n.path("launches"), s::launches);
			burst(n.path("views"), s::views);
			burst(n.path("likes"), s::likes);
			burst(n.path("saves"), s::saves);
			s.likedByMe = n.path("likedByMe").asBoolean(false);
			s.savedByMe = n.path("savedByMe").asBoolean(false);
			s.myReactionDays = n.path("myReactionDays").asDouble(3);
		}
		for (JsonNode n : root.path("invites")) {
			plan.invite(s(n, "service"), s(n, "inviter"), s(n, "invitee"), s(n, "status"), n.path("days").asDouble(),
					n.path("respondedDays").asDouble());
		}
		for (JsonNode n : root.path("moderations")) {
			JsonNode t = n.path("target");
			DemoPlan.Moderation m = plan.moderate(DemoPlan.Kind.valueOf(s(n, "kind")),
					new DemoPlan.Target(DemoPlan.TargetType.valueOf(s(t, "type")), s(t, "key")), n.path("days").asDouble());
			for (JsonNode r : n.path("reports")) {
				m.report(s(r, "reporter"), s(r, "reason"), s(r, "detail"));
			}
			m.actor = s(n, "actor");
			m.note = s(n, "note");
			m.handledDays = n.path("handledDays").asDouble();
		}
		for (JsonNode n : root.path("sanctions")) {
			plan.sanction(s(n, "user"), s(n, "action"), s(n, "actor"), s(n, "reason"), n.path("days").asDouble());
		}
		root.path("raters").forEach(r -> plan.raters.add(r.asString()));
		JsonNode draft = root.path("draft");
		if (draft.isObject() && draft.hasNonNull("json")) {
			plan.draft = new DemoPlan.Draft(s(draft, "json"), draft.path("days").asDouble());
		}
		return plan;
	}

	private static DemoPlan.Cmt comment(JsonNode c) {
		DemoPlan.Cmt cmt = new DemoPlan.Cmt(s(c, "key"), s(c, "author"), s(c, "text"), c.path("days").asDouble());
		cmt.anonymous = c.path("anonymous").asBoolean(false);
		cmt.editedDays = d(c, "editedDays");
		cmt.deleted = c.path("deleted").asBoolean(false);
		for (JsonNode r : c.path("replies")) {
			cmt.replies.add(comment(r));
		}
		return cmt;
	}

	private interface BurstSink {
		DemoPlan.Svc add(int count, double fromDays, double toDays);
	}

	private static void burst(JsonNode list, BurstSink sink) {
		for (JsonNode b : list) {
			sink.add(b.path("count").asInt(), b.path("fromDays").asDouble(), b.path("toDays").asDouble());
		}
	}

	private static List<String> list(JsonNode n) {
		List<String> out = new ArrayList<>();
		n.forEach(v -> out.add(v.asString()));
		return List.copyOf(out);
	}

	private static String s(JsonNode n, String key) {
		JsonNode v = n.path(key);
		return v.isMissingNode() || v.isNull() ? null : v.asString();
	}

	private static Double d(JsonNode n, String key) {
		JsonNode v = n.path(key);
		return v.isMissingNode() || v.isNull() ? null : v.asDouble();
	}

	private static String or(String value, String fallback) {
		return value == null ? fallback : value;
	}

}
