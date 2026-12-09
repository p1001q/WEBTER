package com.webter.domain.community.service;

import com.webter.domain.community.dto.CommunityInput.Board;
import com.webter.domain.community.dto.CommunityInput.Choice;
import com.webter.domain.community.dto.CommunityInput.CreatePost;
import com.webter.domain.community.dto.CommunityInput.UpdatePost;
import com.webter.domain.community.dto.CommunityView.Attached;
import com.webter.domain.community.dto.CommunityView.Author;
import com.webter.domain.community.dto.CommunityView.Card;
import com.webter.domain.community.dto.CommunityView.Count;
import com.webter.domain.community.dto.CommunityView.Detail;
import com.webter.domain.community.dto.CommunityView.Launch;
import com.webter.domain.community.dto.CommunityView.MyOpinion;
import com.webter.domain.community.dto.CommunityView.Poll;
import com.webter.domain.community.dto.CommunityView.Reaction;
import com.webter.domain.community.dto.CommunityView.ServiceCard;
import com.webter.domain.community.exception.CommunityErrorCode;
import com.webter.domain.reaction.dto.CursorPage;
import com.webter.domain.reaction.dto.CursorPage.Position;
import com.webter.domain.upload.service.ImageUploadUsage;
import com.webter.domain.upload.service.ImageVerifier;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.net.URI;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 소통터 게시글(정책 Q109~149·Q353). To.제작자·To.사용자·웹터 공개 건의가 같은 구조를 쓴다. 비회원은 열람만 하고,
 * 쓰기는 가입을 마친 비정지 회원이 개인 명의로만 한다. 게시판 유형은 만든 뒤 바꿀 수 없고(DB 트리거로도 막는다), 임시저장·팀 명의는
 * 없다. 게시글은 도배를 막기 위해 회원당 일정 간격(기본 10초)으로만 올릴 수 있고, 하루 개수 제한은 없다(공개 건의도 같은 간격을 쓴다).
 */
@Service
@RequiredArgsConstructor
public class CommunityPostService {

	/** 게시글 등록 간격(초)의 기본값. 도배를 막기 위해 같은 회원은 이 간격 안에 다시 올릴 수 없다 */
	public static final int DEFAULT_COOLDOWN_SECONDS = 10;

	@Value("${app.community.post-cooldown-seconds:" + DEFAULT_COOLDOWN_SECONDS + "}")
	private int cooldownSeconds;

	private static final ZoneId KST = ZoneId.of("Asia/Seoul");

	private static final Pattern SAFE_IMAGE_URL = Pattern.compile("^[A-Za-z0-9:/._~-]{1,2048}$");

	private final JdbcClient jdbc;

	private final CommunityMembers members;

	private final ImageVerifier images;

	private final ImageUploadUsage imageUsage;

	/** 게시글 행(잠금 후 읽은 값). */
	record PostRow(long id, String board, UUID authorId, String visibility, String title, String body,
			List<String> images, boolean pollClosed, boolean opinionEnabled, boolean forceDisabled,
			boolean answered) {
	}

	// ---- 목록·상세 ----

	private static final String CARD = """
			SELECT p.post_id, p.board, p.title, p.created_at, p.suggestion_status, (p.official_answer IS NOT NULL) AS answered,
			       u.user_id AS a_id, u.username AS a_handle, u.nickname AS a_nick, u.avatar_url AS a_avatar,
			       u.visibility_status AS a_vis,
			       (SELECT count(*) FROM community_opinions o
			         WHERE o.post_id = p.post_id AND o.visibility_status = 'PUBLIC') AS opinions,
			       (SELECT count(*) FROM community_opinions co JOIN services sv ON sv.service_id = co.service_id
			         WHERE co.post_id = p.post_id AND co.visibility_status = 'PUBLIC' AND sv.visibility_status = 'PUBLIC') AS services,
			       CASE WHEN p.board = 'DEVELOPER'
			            THEN (SELECT count(*) FROM community_launch_subscriptions l WHERE l.post_id = p.post_id)
			            ELSE (SELECT count(*) FROM community_empathies e WHERE e.post_id = p.post_id) END AS reactions,
			       CASE WHEN CAST(:viewer AS uuid) IS NULL THEN FALSE
			            WHEN p.board = 'DEVELOPER' THEN EXISTS (SELECT 1 FROM community_launch_subscriptions l
			                 WHERE l.post_id = p.post_id AND l.user_id = CAST(:viewer AS uuid))
			            ELSE EXISTS (SELECT 1 FROM community_empathies e
			                 WHERE e.post_id = p.post_id AND e.user_id = CAST(:viewer AS uuid)) END AS viewer_reacted,
			       EXISTS (SELECT 1 FROM community_launches c WHERE c.post_id = p.post_id) AS launched
			FROM community_posts p JOIN users u ON u.user_id = p.author_id
			""";

	private static Author author(ResultSet rs, String id, String handle, String nick, String avatar, String vis)
			throws SQLException {
		boolean moderated = !"PUBLIC".equals(rs.getString(vis));
		return new Author(rs.getString(id), moderated ? null : rs.getString(handle),
				moderated ? "비공개 닉네임" : rs.getString(nick), moderated ? null : rs.getString(avatar), moderated);
	}

	private static Card card(ResultSet rs) throws SQLException {
		return new Card(rs.getString("post_id"), rs.getString("board"), rs.getString("title"),
				author(rs, "a_id", "a_handle", "a_nick", "a_avatar", "a_vis"), rs.getTimestamp("created_at").toInstant(),
				rs.getLong("opinions"), rs.getLong("services"), rs.getLong("reactions"), rs.getBoolean("viewer_reacted"),
				rs.getBoolean("launched"), rs.getString("suggestion_status"), rs.getBoolean("answered"));
	}

	/** 목록. sort는 latest(최신순)·oldest(과거순) 또는 reactions(To.제작자·건의는 공감순, To.사용자는 출시 알림 신청순). */
	@Transactional(readOnly = true)
	public CursorPage<Card> list(UUID viewer, Board board, String q, String sort, String cursor, int limit) {
		CursorPage.checkLimit(limit);
		boolean byReactions = "reactions".equals(sort);
		boolean oldest = "oldest".equals(sort);
		if (!byReactions && !oldest && sort != null && !sort.isBlank() && !"latest".equals(sort)) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		String term = q == null || q.isBlank() ? null : q.strip();
		if (term != null && term.length() > 60) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		String scope = "community:" + (board == null ? "ALL" : board.name()) + ":" + (byReactions ? "r" : oldest ? "o" : "l") + ":"
				+ (term == null ? "0" : Integer.toHexString(term.hashCode()));
		Position after = Position.decode(cursor, scope);
		String where = " WHERE p.visibility_status = 'PUBLIC'" + (board == null ? "" : " AND p.board = :board")
				+ (term == null ? "" : " AND (p.title ILIKE :q ESCAPE '\\' OR p.body ILIKE :q ESCAPE '\\'"
						// 작성자 닉네임도 찾되, 비공개 처리된 작성자의 닉네임은 검색 대상이 아니다
						+ " OR (u.visibility_status = 'PUBLIC' AND u.nickname ILIKE :q ESCAPE '\\'))");
		String seek = byReactions ? """
				 WHERE (c.reactions < :rank OR (c.reactions = :rank AND (c.created_at < :date
				        OR (c.created_at = :date AND c.post_id < :id))))
				 ORDER BY c.reactions DESC, c.created_at DESC, c.post_id DESC LIMIT :n""" : oldest ? """
				 WHERE (c.created_at > :date OR (c.created_at = :date AND c.post_id > :id))
				 ORDER BY c.created_at ASC, c.post_id ASC LIMIT :n""" : """
				 WHERE (c.created_at < :date OR (c.created_at = :date AND c.post_id < :id))
				 ORDER BY c.created_at DESC, c.post_id DESC LIMIT :n""";
		var spec = jdbc.sql("SELECT * FROM (" + CARD + where + ") c " + seek)
			.param("viewer", viewer)
			.param("date", Timestamp.from(after == null ? (oldest ? Instant.parse("1970-01-01T00:00:00Z") : Instant.parse("9999-12-31T23:59:59Z")) : after.date()))
			.param("id", after == null ? (oldest ? 0L : Long.MAX_VALUE) : after.id())
			.param("n", limit + 1);
		if (byReactions) {
			spec = spec.param("rank", after == null ? Long.MAX_VALUE : after.rank());
		}
		if (board != null) {
			spec = spec.param("board", board.name());
		}
		if (term != null) {
			spec = spec.param("q", "%" + term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
		}
		List<Card> rows = spec.query((rs, i) -> card(rs)).list();
		List<Card> shown = rows.subList(0, Math.min(rows.size(), limit));
		String next = null;
		if (rows.size() > limit) {
			Card last = shown.getLast();
			next = new Position(last.createdAt(), Long.parseLong(last.id()), last.reactionCount()).encode(scope);
		}
		return new CursorPage<>(shown, next);
	}

	/** 내가 쓴 게시글(최신순, 50개). 운영 조치로 숨겨진 글도 본인에게는 보인다. */
	@Transactional(readOnly = true)
	public List<Card> mine(UUID viewer) {
		members.find(viewer);
		return jdbc
			.sql(CARD + " WHERE p.author_id = CAST(:viewer AS uuid) ORDER BY p.created_at DESC, p.post_id DESC LIMIT 50")
			.param("viewer", viewer)
			.query((rs, i) -> card(rs))
			.list();
	}

	private record DetailRow(String id, String board, String title, String body, Instant createdAt, Instant updatedAt,
			boolean opinionEnabled, boolean forceDisabled, String surveyUrl, Instant pollClosedAt,
			String suggestionStatus, String officialAnswer, Instant answeredAt, String visibility, UUID authorId,
			List<String> images, Author author, long opinions, long reactions, boolean viewerReacted,
			boolean hasVotes, boolean globalOff) {
	}

	@Transactional(readOnly = true)
	public Detail detail(UUID viewer, long postId) {
		DetailRow d = jdbc.sql("""
				SELECT p.post_id, p.board, p.title, p.body, p.created_at, p.updated_at, p.opinion_enabled,
				       p.opinion_force_disabled, p.survey_url, p.poll_closed_at, p.suggestion_status, p.official_answer,
				       p.answered_at, p.visibility_status, p.author_id,
				       (SELECT coalesce(array_agg(x ORDER BY ord), '{}') FROM jsonb_array_elements_text(p.images) WITH ORDINALITY t(x, ord)) AS images,
				       u.user_id AS a_id, u.username AS a_handle, u.nickname AS a_nick, u.avatar_url AS a_avatar,
				       u.visibility_status AS a_vis,
				       (SELECT count(*) FROM community_opinions o WHERE o.post_id = p.post_id AND o.visibility_status = 'PUBLIC') AS opinions,
				       CASE WHEN p.board = 'DEVELOPER'
				            THEN (SELECT count(*) FROM community_launch_subscriptions l WHERE l.post_id = p.post_id)
				            ELSE (SELECT count(*) FROM community_empathies e WHERE e.post_id = p.post_id) END AS reactions,
				       CASE WHEN CAST(:viewer AS uuid) IS NULL THEN FALSE
				            WHEN p.board = 'DEVELOPER' THEN EXISTS (SELECT 1 FROM community_launch_subscriptions l
				                 WHERE l.post_id = p.post_id AND l.user_id = CAST(:viewer AS uuid))
				            ELSE EXISTS (SELECT 1 FROM community_empathies e
				                 WHERE e.post_id = p.post_id AND e.user_id = CAST(:viewer AS uuid)) END AS viewer_reacted,
				       EXISTS (SELECT 1 FROM community_votes v WHERE v.post_id = p.post_id) AS has_votes,
				       (SELECT opinions_disabled FROM community_settings WHERE settings_id = 1) AS global_off
				FROM community_posts p JOIN users u ON u.user_id = p.author_id WHERE p.post_id = :p
				""")
			.param("viewer", viewer)
			.param("p", postId)
			.query((rs, i) -> new DetailRow(rs.getString("post_id"), rs.getString("board"), rs.getString("title"),
					rs.getString("body"), rs.getTimestamp("created_at").toInstant(),
					rs.getTimestamp("updated_at").toInstant(), rs.getBoolean("opinion_enabled"),
					rs.getBoolean("opinion_force_disabled"), rs.getString("survey_url"),
					instant(rs.getTimestamp("poll_closed_at")), rs.getString("suggestion_status"),
					rs.getString("official_answer"), instant(rs.getTimestamp("answered_at")),
					rs.getString("visibility_status"), rs.getObject("author_id", UUID.class),
					List.of((String[]) rs.getArray("images").getArray()),
					author(rs, "a_id", "a_handle", "a_nick", "a_avatar", "a_vis"), rs.getLong("opinions"),
					rs.getLong("reactions"), rs.getBoolean("viewer_reacted"), rs.getBoolean("has_votes"),
					rs.getBoolean("global_off")))
			.optional()
			.orElseThrow(() -> new BusinessException(CommunityErrorCode.POST_NOT_FOUND));
		boolean isAuthor = viewer != null && viewer.equals(d.authorId());
		if (!"PUBLIC".equals(d.visibility()) && !isAuthor) {
			throw new BusinessException(CommunityErrorCode.POST_NOT_FOUND);
		}
		long postIdValue = Long.parseLong(d.id());
		boolean developer = "DEVELOPER".equals(d.board());
		boolean viewerAdmin = viewer != null && members.find(viewer).admin();
		boolean blocked = d.forceDisabled() || d.globalOff();
		boolean launched = developer && launched(postIdValue);
		MyOpinion mine = viewer == null ? null : jdbc.sql("""
				SELECT o.opinion_id, o.content, o.visibility_status, s.service_id, s.name, s.tagline, s.icon_url
				FROM community_opinions o
				LEFT JOIN services s ON s.service_id = o.service_id AND s.visibility_status = 'PUBLIC'
				WHERE o.post_id = :p AND o.author_id = :u""")
			.param("p", postIdValue)
			.param("u", viewer)
			.query((rs, i) -> new MyOpinion(rs.getString(1), rs.getString(2), rs.getString(3),
					rs.getString(4) == null ? null
							: new ServiceCard(rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7))))
			.optional()
			.orElse(null);
		return new Detail(d.id(), d.board(), d.title(), d.body(), d.images(), d.author(), d.createdAt(), d.updatedAt(),
				isAuthor, d.viewerReacted(), d.reactions(), d.opinions(), !blocked, blocked,
				d.surveyUrl(), developer && pollEnabled(postIdValue) ? poll(postIdValue, d.pollClosedAt() == null, viewer) : null,
				developer && d.hasVotes(), developer ? launch(postIdValue) : null, launched,
				"USER".equals(d.board()) ? services(postIdValue, viewer, d.authorId(), viewerAdmin) : List.of(),
				d.suggestionStatus(), d.officialAnswer(), d.answeredAt(), mine, d.visibility());
	}

	private static Instant instant(Timestamp t) {
		return t == null ? null : t.toInstant();
	}

	private boolean launched(long postId) {
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM community_launches WHERE post_id = :p)")
			.param("p", postId)
			.query(Boolean.class)
			.single();
	}

	private Poll poll(long postId, boolean open, UUID viewer) {
		long[] counts = new long[3];
		jdbc.sql("SELECT choice, count(*) FROM community_votes WHERE post_id = :p GROUP BY choice")
			.param("p", postId)
			.query((rs, i) -> {
				counts[Choice.valueOf(rs.getString(1)).ordinal()] = rs.getLong(2);
				return null;
			})
			.list();
		long total = counts[0] + counts[1] + counts[2];
		String mine = viewer == null ? null : jdbc
			.sql("SELECT choice FROM community_votes WHERE post_id = :p AND user_id = :u")
			.param("p", postId)
			.param("u", viewer)
			.query(String.class)
			.optional()
			.orElse(null);
		return new Poll(open, total, count(counts[0], total), count(counts[1], total), count(counts[2], total), mine);
	}

	private static Count count(long n, long total) {
		return new Count(n, total == 0 ? 0 : Math.round(n * 1000.0 / total) / 10.0);
	}

	/** 출시 서비스 카드. 서비스가 지금 공개 상태가 아니면 카드 내용은 내려가지 않는다(비공개 데이터 접근 금지). */
	Launch launch(long postId) {
		return jdbc.sql("""
				SELECT c.message, c.created_at, c.service_id, s.name, s.tagline, s.icon_url, s.visibility_status
				FROM community_launches c LEFT JOIN services s ON s.service_id = c.service_id WHERE c.post_id = :p""")
			.param("p", postId)
			.query((rs, i) -> {
				boolean visible = "PUBLIC".equals(rs.getString("visibility_status"));
				ServiceCard card = visible ? new ServiceCard(rs.getString("service_id"), rs.getString("name"),
						rs.getString("tagline"), rs.getString("icon_url")) : null;
				return new Launch(card, rs.getString("message"), rs.getTimestamp("created_at").toInstant());
			})
			.optional()
			.orElse(null);
	}

	private List<Attached> services(long postId, UUID viewer, UUID postAuthor, boolean viewerAdmin) {
		return jdbc.sql("""
				SELECT a.attachment_id, a.created_at, a.attached_by, sv.service_id, sv.name, sv.tagline, sv.icon_url,
				       u.user_id AS a_id, u.username AS a_handle, u.nickname AS a_nick, u.avatar_url AS a_avatar,
				       u.visibility_status AS a_vis
				FROM community_post_services a
				JOIN services sv ON sv.service_id = a.service_id
				LEFT JOIN users u ON u.user_id = a.attached_by
				WHERE a.post_id = :p AND a.visibility_status = 'PUBLIC' AND sv.visibility_status = 'PUBLIC'
				ORDER BY a.created_at, a.attachment_id""")
			.param("p", postId)
			.query((rs, i) -> {
				UUID by = rs.getObject("attached_by", UUID.class);
				boolean canRemove = viewer != null && (viewer.equals(by) || viewer.equals(postAuthor) || viewerAdmin);
				return new Attached(rs.getString("attachment_id"),
						new ServiceCard(rs.getString("service_id"), rs.getString("name"), rs.getString("tagline"),
								rs.getString("icon_url")),
						by == null ? null : author(rs, "a_id", "a_handle", "a_nick", "a_avatar", "a_vis"), canRemove,
						rs.getTimestamp("created_at").toInstant());
			})
			.list();
	}

	// ---- 작성·수정·삭제 ----

	@Transactional
	public Detail create(UUID me, CreatePost in) {
		members.requireWriter(me);
		String board = in.board().name();
		String title = in.title().strip();
		if (title.isEmpty()) {
			throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
		}
		List<String> urls = in.images() == null ? List.of() : in.images();
		verifyImages(me, urls, List.of());
		String survey = surveyUrl(board, in.surveyUrl());
		// 이미지 확인이 끝난 뒤에 회원 행을 잠가 한도 판정만 짧게 직렬화한다
		members.requireWriterLocked(me);
		int counted = jdbc.sql("""
				INSERT INTO community_post_cooldown (user_id, last_posted_at) VALUES (:u, now())
				ON CONFLICT (user_id) DO UPDATE SET last_posted_at = now()
				WHERE community_post_cooldown.last_posted_at <= now() - make_interval(secs => :secs)""")
			.param("u", me)
			.param("secs", cooldownSeconds)
			.update();
		if (counted == 0) {
			throw new BusinessException(CommunityErrorCode.POST_COOLDOWN);
		}
		long id = jdbc.sql("""
				INSERT INTO community_posts (board, author_id, title, body, images, opinion_enabled, survey_url, poll_enabled, suggestion_status)
				VALUES (:board, :u, :title, :body, CAST(:images AS jsonb), :op, :survey, :poll, CASE WHEN :board = 'SUGGESTION' THEN 'RECEIVED' END)
				RETURNING post_id""")
			.param("board", board)
			.param("u", me)
			.param("title", title)
			.param("body", in.body() == null ? "" : in.body())
			.param("images", json(urls))
			.param("op", in.opinionEnabled() == null || in.opinionEnabled())
			.param("poll", in.pollEnabled() == null || in.pollEnabled())
			.param("survey", survey)
			.query(Long.class)
			.single();
		return detail(me, id);
	}

	@Transactional
	public Detail update(UUID me, long postId, UpdatePost in) {
		members.requireWriter(me);
		PostRow post = lock(postId);
		requireAuthor(post, me);
		String title = in.title().strip();
		String body = in.body() == null ? "" : in.body();
		List<String> urls = in.images() == null ? List.of() : in.images();
		boolean contentChanged = !title.equals(post.title()) || !body.equals(post.body()) || !urls.equals(post.images());
		// 최초 유효 투표 이후에는 제목·본문·이미지를 바꿀 수 없다(같은 값으로 저장하는 것은 허용)
		if (contentChanged && "DEVELOPER".equals(post.board()) && hasVotes(postId)) {
			throw new BusinessException(CommunityErrorCode.POLL_LOCKED_EDIT);
		}
		verifyImages(me, urls, post.images());
		String survey = surveyUrl(post.board(), in.surveyUrl());
		jdbc.sql("""
				UPDATE community_posts SET title = :title, body = :body, images = CAST(:images AS jsonb),
				       survey_url = :survey, updated_at = now() WHERE post_id = :p""")
			.param("title", title)
			.param("body", body)
			.param("images", json(urls))
			.param("survey", survey)
			.param("p", postId)
			.update();
		return detail(me, postId);
	}

	@Transactional
	public void delete(UUID me, long postId) {
		members.requireWriter(me);
		PostRow post = lock(postId);
		requireAuthor(post, me);
		if (post.answered()) {
			throw new BusinessException(CommunityErrorCode.ANSWERED_DELETE);
		}
		jdbc.sql("DELETE FROM community_posts WHERE post_id = :p").param("p", postId).update();
	}

	/** 작성자가 의견 받기를 켜고 끈다. 운영진의 강제 비활성화는 별도 열이라 이 값과 무관하게 우선한다. */
	@Transactional
	public Detail setOpinionEnabled(UUID me, long postId, boolean enabled) {
		members.requireWriter(me);
		PostRow post = lock(postId);
		requireAuthor(post, me);
		jdbc.sql("UPDATE community_posts SET opinion_enabled = :e, updated_at = now() WHERE post_id = :p")
			.param("e", enabled)
			.param("p", postId)
			.update();
		return detail(me, postId);
	}

	// ---- 공감(To.제작자·건의) ----

	@Transactional
	public Reaction empathize(UUID me, long postId, boolean on) {
		members.requireWriter(me);
		PostRow post = lockShared(postId);
		if ("DEVELOPER".equals(post.board())) {
			throw new BusinessException(CommunityErrorCode.WRONG_BOARD);
		}
		if (on) {
			if (me.equals(post.authorId())) {
				throw new BusinessException(CommunityErrorCode.SELF_REACTION);
			}
			jdbc.sql("INSERT INTO community_empathies (post_id, user_id) VALUES (:p, :u) ON CONFLICT DO NOTHING")
				.param("p", postId)
				.param("u", me)
				.update();
		}
		else {
			jdbc.sql("DELETE FROM community_empathies WHERE post_id = :p AND user_id = :u")
				.param("p", postId)
				.param("u", me)
				.update();
		}
		long count = jdbc.sql("SELECT count(*) FROM community_empathies WHERE post_id = :p")
			.param("p", postId)
			.query(Long.class)
			.single();
		return new Reaction(on, count);
	}

	// ---- 출시 알림 신청(To.사용자) ----

	/** 출시 알림 신청·취소. 발송이 끝난 글에는 새로 신청할 수 없다(발송과 같은 글 행 잠금으로 직렬화). */
	@Transactional
	public Reaction subscribe(UUID me, long postId, boolean on) {
		members.requireWriter(me);
		PostRow post = lockShared(postId);
		if (!"DEVELOPER".equals(post.board())) {
			throw new BusinessException(CommunityErrorCode.WRONG_BOARD);
		}
		if (on) {
			if (me.equals(post.authorId())) {
				throw new BusinessException(CommunityErrorCode.SELF_REACTION);
			}
			if (launched(postId)) {
				throw new BusinessException(CommunityErrorCode.LAUNCH_CLOSED);
			}
			jdbc.sql("INSERT INTO community_launch_subscriptions (post_id, user_id) VALUES (:p, :u) ON CONFLICT DO NOTHING")
				.param("p", postId)
				.param("u", me)
				.update();
		}
		else {
			jdbc.sql("DELETE FROM community_launch_subscriptions WHERE post_id = :p AND user_id = :u")
				.param("p", postId)
				.param("u", me)
				.update();
		}
		long count = jdbc.sql("SELECT count(*) FROM community_launch_subscriptions WHERE post_id = :p")
			.param("p", postId)
			.query(Long.class)
			.single();
		return new Reaction(on, count);
	}

	// ---- 사용 의향 투표(To.사용자 상세에서만) ----

	/** 투표하거나 선택을 바꾼다. 자기 글에는 투표할 수 없고 종료 뒤에는 바꿀 수 없다. */
	@Transactional
	public Poll vote(UUID me, long postId, Choice choice) {
		members.requireWriter(me);
		PostRow post = lock(postId);
		requirePublic(post);
		if (!"DEVELOPER".equals(post.board())) {
			throw new BusinessException(CommunityErrorCode.WRONG_BOARD);
		}
		if (!pollEnabled(postId)) {
			throw new BusinessException(CommunityErrorCode.POLL_DISABLED);
		}
		if (me.equals(post.authorId())) {
			throw new BusinessException(CommunityErrorCode.SELF_REACTION);
		}
		if (post.pollClosed()) {
			throw new BusinessException(CommunityErrorCode.POLL_CLOSED);
		}
		jdbc.sql("""
				INSERT INTO community_votes (post_id, user_id, choice) VALUES (:p, :u, :c)
				ON CONFLICT (post_id, user_id) DO UPDATE SET choice = EXCLUDED.choice, updated_at = now()""")
			.param("p", postId)
			.param("u", me)
			.param("c", choice.name())
			.update();
		return poll(postId, true, me);
	}

	@Transactional
	public Poll cancelVote(UUID me, long postId) {
		members.requireWriter(me);
		PostRow post = lock(postId);
		requirePublic(post);
		if (!"DEVELOPER".equals(post.board())) {
			throw new BusinessException(CommunityErrorCode.WRONG_BOARD);
		}
		if (!pollEnabled(postId)) {
			throw new BusinessException(CommunityErrorCode.POLL_DISABLED);
		}
		if (post.pollClosed()) {
			throw new BusinessException(CommunityErrorCode.POLL_CLOSED);
		}
		jdbc.sql("DELETE FROM community_votes WHERE post_id = :p AND user_id = :u").param("p", postId).param("u", me).update();
		return poll(postId, true, me);
	}

	/** 작성자가 투표를 직접 종료한다. 다시 열 수 없고, 이미 종료했으면 그대로 둔다. */
	@Transactional
	public Poll closePoll(UUID me, long postId) {
		members.requireWriter(me);
		PostRow post = lock(postId);
		requireAuthor(post, me);
		if (!"DEVELOPER".equals(post.board())) {
			throw new BusinessException(CommunityErrorCode.WRONG_BOARD);
		}
		jdbc.sql("UPDATE community_posts SET poll_closed_at = coalesce(poll_closed_at, now()) WHERE post_id = :p")
			.param("p", postId)
			.update();
		return poll(postId, false, me);
	}

	// ---- 내부 도움 ----

	PostRow lock(long postId) {
		return read(postId, "FOR UPDATE");
	}

	PostRow lockShared(long postId) {
		PostRow post = read(postId, "FOR SHARE");
		requirePublic(post);
		return post;
	}

	private boolean pollEnabled(long postId) {
		return jdbc.sql("SELECT poll_enabled FROM community_posts WHERE post_id = :p").param("p", postId).query(Boolean.class)
			.optional().orElse(true);
	}

	private PostRow read(long postId, String lock) {
		return jdbc.sql("""
				SELECT post_id, board, author_id, visibility_status, title, body,
				       (SELECT coalesce(array_agg(x ORDER BY ord), '{}') FROM jsonb_array_elements_text(images) WITH ORDINALITY t(x, ord)) AS images,
				       poll_closed_at IS NOT NULL AS closed, opinion_enabled, opinion_force_disabled,
				       official_answer IS NOT NULL AS answered
				FROM community_posts WHERE post_id = :p
				""" + lock)
			.param("p", postId)
			.query((rs, i) -> new PostRow(rs.getLong(1), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4),
					rs.getString(5), rs.getString(6), List.of((String[]) rs.getArray(7).getArray()), rs.getBoolean(8),
					rs.getBoolean(9), rs.getBoolean(10), rs.getBoolean(11)))
			.optional()
			.orElseThrow(() -> new BusinessException(CommunityErrorCode.POST_NOT_FOUND));
	}

	static void requirePublic(PostRow post) {
		if (!"PUBLIC".equals(post.visibility())) {
			throw new BusinessException(CommunityErrorCode.POST_NOT_FOUND);
		}
	}

	private static void requireAuthor(PostRow post, UUID me) {
		if (!me.equals(post.authorId())) {
			throw new BusinessException(
					"PUBLIC".equals(post.visibility()) ? CommunityErrorCode.NOT_AUTHOR : CommunityErrorCode.POST_NOT_FOUND);
		}
	}

	private boolean hasVotes(long postId) {
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM community_votes WHERE post_id = :p)")
			.param("p", postId)
			.query(Boolean.class)
			.single();
	}

	/** 새로 연결하는 이미지만 이 서버가 올린 본인 이미지인지, 저장소에 있는지 확인한다. 최대 5장·중복 불가. */
	private void verifyImages(UUID me, List<String> urls, List<String> already) {
		if (urls.size() > 5 || new HashSet<>(urls).size() != urls.size()) {
			throw new BusinessException(CommunityErrorCode.INVALID_IMAGE);
		}
		for (String url : urls) {
			if (already.contains(url)) {
				continue;
			}
			if (!SAFE_IMAGE_URL.matcher(url).matches() || !images.isOwnUrl(url)) {
				throw new BusinessException(CommunityErrorCode.INVALID_IMAGE);
			}
			imageUsage.requireOwner(me, url);
			images.verify(url);
		}
	}

	private static String json(List<String> urls) {
		List<String> quoted = new ArrayList<>();
		for (String url : urls) {
			quoted.add("\"" + url + "\"");
		}
		return "[" + String.join(",", quoted) + "]";
	}

	/** 외부 설문 링크는 To.사용자에서만, https 주소 1개까지. */
	private static String surveyUrl(String board, String raw) {
		if (raw == null || raw.isBlank()) {
			return null;
		}
		if (!"DEVELOPER".equals(board)) {
			throw new BusinessException(CommunityErrorCode.INVALID_BOARD_FIELD);
		}
		String url = raw.strip();
		try {
			URI uri = URI.create(url);
			if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null
					|| url.chars().anyMatch(c -> c <= 0x20 || c == '"' || c == '\\')) {
				throw new IllegalArgumentException();
			}
		}
		catch (IllegalArgumentException ex) {
			throw new BusinessException(CommunityErrorCode.INVALID_SURVEY_URL);
		}
		return url;
	}

}
