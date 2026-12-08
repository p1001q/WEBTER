package com.webter.domain.comment.service;

import static com.webter.domain.reaction.service.InteractionText.requireContent;

import com.webter.domain.comment.dto.CommentInput;
import com.webter.domain.comment.dto.CommentSort;
import com.webter.domain.comment.dto.CommentView;
import com.webter.domain.comment.entity.ServiceComment;
import com.webter.domain.comment.repository.CommentPageRepository;
import com.webter.domain.comment.repository.CommentReactionRepository;
import com.webter.domain.comment.repository.ServiceCommentRepository;
import com.webter.domain.comment.repository.ServiceCommentRepository.ReplyCount;
import com.webter.domain.notification.service.NotificationPublisher;
import com.webter.domain.reaction.dto.CursorPage;
import com.webter.domain.reaction.dto.CursorPage.Position;
import com.webter.domain.reaction.dto.InteractionAuthor;
import com.webter.domain.reaction.exception.InteractionErrorCode;
import com.webter.domain.reaction.service.ServiceInteractionAccess;
import com.webter.domain.webservice.entity.WebService;
import com.webter.global.entity.VisibilityStatus;
import com.webter.global.exception.BusinessException;
import com.webter.global.exception.CommonErrorCode;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CommentService {

	private final ServiceInteractionAccess access;
	private final ServiceCommentRepository comments;
	private final CommentPageRepository pages;
	private final CommentReactionRepository reactions;
	private final NotificationPublisher notifications;

	/**
	 * 댓글(parentId 없음) 또는 한 댓글의 답글. sort는 댓글 목록에만 적용하고 답글은 항상 작성 순이다.
	 * 정렬은 서비스의 전체 댓글에 적용되며 다음 페이지 커서가 정렬 기준과 위치를 함께 담는다.
	 */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public CursorPage<CommentView> list(long serviceId, UUID viewerId, Long parentId, CommentSort sort, String cursor,
			int limit) {
		var service = access.read(serviceId);
		CursorPage.checkLimit(limit);
		if (parentId != null && findPublic(service, parentId).getParent() != null) {
			throw new BusinessException(CommonErrorCode.NOT_FOUND);
		}
		CommentSort effective = parentId == null && sort != null ? sort : CommentSort.OLDEST;
		String scope = "comment:" + serviceId + ":" + parentId + ":" + effective;
		Position after = Position.decode(cursor, scope);
		var rows = pages.findPage(serviceId, parentId, effective, after, limit + 1);
		var positions = rows.subList(0, Math.min(rows.size(), limit));
		var byId = comments.findAllWithAuthor(positions.stream().map(Position::id).toList()).stream()
			.collect(Collectors.toMap(ServiceComment::getId, c -> c));
		var page = positions.stream().map(p -> byId.get(p.id())).filter(java.util.Objects::nonNull).toList();
		var counts = parentId == null ? replyCounts(page) : Map.<Long, Long>of();
		var items = views(page, viewerId, counts);
		var last = positions.isEmpty() ? null : positions.getLast();
		return new CursorPage<>(items, rows.size() > limit ? last.encode(scope) : null);
	}

	/**
	 * 목록 밖에 있는 댓글·답글 한 건(알림·내 활동 링크로 이동할 때). 공개된 글만 돌려주고, 답글이면 parent로 원 댓글을 알 수 있다.
	 * 삭제 표시만 남은 댓글은 이어진 공개 답글이 있을 때만 보인다.
	 */
	@Transactional(readOnly = true)
	public CommentView one(long serviceId, long commentId, UUID viewerId) {
		var service = access.read(serviceId);
		ServiceComment comment = findPublic(service, commentId);
		if (comment.getDeletedAt() != null && !comments.existsLiveReply(comment)) {
			throw new BusinessException(CommonErrorCode.NOT_FOUND);
		}
		return views(List.of(comment), viewerId, comment.getParent() == null ? replyCounts(List.of(comment)) : Map.of())
			.getFirst();
	}

	/** 댓글 추천을 설정(on)하거나 취소한다. 답글·본인 댓글·삭제된 댓글에는 할 수 없다. 여러 번 보내도 결과가 같다. */
	@Transactional
	public CommentView react(long serviceId, long commentId, UUID viewerId, boolean on) {
		var context = access.write(serviceId, viewerId);
		ServiceComment comment = findPublic(context.service(), commentId);
		if (comment.getDeletedAt() != null) {
			throw new BusinessException(CommonErrorCode.NOT_FOUND);
		}
		// 추천은 댓글에만 있고 답글에는 없다. 본인 댓글에도 누를 수 없다
		if (comment.getParent() != null || isAuthor(comment, viewerId)) {
			throw new BusinessException(CommonErrorCode.FORBIDDEN);
		}
		if (on) {
			reactions.add(commentId, viewerId);
		}
		else {
			reactions.remove(commentId, viewerId);
		}
		return views(List.of(comment), viewerId, comment.getParent() == null ? replyCounts(List.of(comment)) : Map.of())
			.getFirst();
	}

	/** 내가 쓴 댓글·답글(최근 순, 공개된 서비스의 삭제하지 않은 글만). 마이페이지에서 서비스를 가리지 않고 모아 본다. */
	@Transactional(readOnly = true)
	public List<CommentView> myComments(UUID viewerId, int limit) {
		CursorPage.checkLimit(limit);
		return views(comments.findMine(viewerId, PageRequest.ofSize(limit)), viewerId, Map.of());
	}

	@Transactional
	public CommentView create(long serviceId, UUID viewerId, CommentInput input) {
		var context = access.write(serviceId, viewerId);
		String text = requireContent(input.text());
		boolean anon = Boolean.TRUE.equals(input.anon());
		if (anon && (context.maker() || !context.service().isAllowAnonymousComments())) {
			throw new BusinessException(InteractionErrorCode.ANONYMOUS_NOT_ALLOWED);
		}
		ServiceComment parent = null;
		if (input.parentId() != null) {
			parent = findPublic(context.service(), parseId(input.parentId()));
			if (parent.getParent() != null || parent.getDeletedAt() != null) {
				throw new BusinessException(InteractionErrorCode.COMMENT_CANNOT_BE_REPLIED_TO);
			}
		}
		ServiceComment comment = comments.save(ServiceComment.builder().webService(context.service())
			.parent(parent).author(context.member()).content(text).anonymous(anon).build());
		if (parent == null) {
			notifications.commentCreated(context.service(), comment.getId(), context.member(), anon);
		}
		else {
			notifications.commentReply(context.service(), comment.getId(), parent.getAuthor(), context.member(), anon);
		}
		return views(List.of(comment), viewerId, Map.of()).getFirst();
	}

	@Transactional
	public CommentView update(long serviceId, long commentId, UUID viewerId, CommentInput input) {
		var context = access.write(serviceId, viewerId);
		ServiceComment comment = findEditable(context.service(), commentId, viewerId);
		comment.edit(requireContent(input.text()));
		comments.flush();
		return views(List.of(comment), viewerId, comment.getParent() == null ? replyCounts(List.of(comment)) : Map.of())
			.getFirst();
	}

	@Transactional
	public void delete(long serviceId, long commentId, UUID viewerId) {
		var context = access.write(serviceId, viewerId);
		remove(findEditable(context.service(), commentId, viewerId));
	}

	/** 운영 조치에서 서비스 행을 잠근 상태로 호출한다. */
	public void removeForModeration(long commentId) {
		remove(comments.findById(commentId).orElseThrow());
	}

	private void remove(ServiceComment comment) {
		if (comments.existsByParent(comment)) {
			comment.leaveTombstone();
			return;
		}
		ServiceComment parent = comment.getParent();
		comments.delete(comment);
		if (parent != null && parent.getDeletedAt() != null) {
			comments.flush();
			if (!comments.existsByParent(parent)) {
				comments.delete(parent);
			}
		}
	}

	private ServiceComment findPublic(WebService service, long id) {
		return comments.findByIdAndWebService(id, service).filter(c -> c.getVisibilityStatus() == VisibilityStatus.PUBLIC)
			.orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
	}

	private ServiceComment findEditable(WebService service, long id, UUID viewerId) {
		ServiceComment comment = findPublic(service, id);
		if (comment.getDeletedAt() != null) {
			throw new BusinessException(CommonErrorCode.NOT_FOUND);
		}
		if (!isAuthor(comment, viewerId)) {
			throw new BusinessException(CommonErrorCode.FORBIDDEN);
		}
		return comment;
	}

	private Map<Long, Long> replyCounts(List<ServiceComment> roots) {
		return roots.isEmpty() ? Map.of() : comments.countReplies(roots.stream().map(ServiceComment::getId).toList())
			.stream().collect(Collectors.toMap(ReplyCount::getParentId, ReplyCount::getTotal));
	}

	private static boolean isAuthor(ServiceComment comment, UUID viewerId) {
		return viewerId != null && comment.getAuthor() != null && viewerId.equals(comment.getAuthor().getId());
	}

	private List<CommentView> views(List<ServiceComment> page, UUID viewerId, Map<Long, Long> replyCounts) {
		boolean canWrite = access.canWrite(viewerId);
		var ids = page.stream().map(ServiceComment::getId).toList();
		var totals = reactions.counts(ids);
		var reacted = reactions.reactedBy(viewerId, ids);
		return page.stream()
			.map(comment -> view(comment, viewerId, canWrite, replyCounts.getOrDefault(comment.getId(), 0L),
				totals.getOrDefault(comment.getId(), 0L), reacted.contains(comment.getId())))
			.toList();
	}

	private static CommentView view(ServiceComment comment, UUID viewerId, boolean canWrite, long replies, long reactionCount,
			boolean reacted) {
		boolean deleted = comment.getDeletedAt() != null;
		boolean mine = !deleted && isAuthor(comment, viewerId);
		String parent = comment.getParent() == null ? null : comment.getParent().getId().toString();
		return new CommentView(comment.getId().toString(), comment.getWebService().getId().toString(), parent,
			deleted ? null : InteractionAuthor.member(comment.getAuthor(), comment.isAnonymous()), comment.getCreatedAt(),
			deleted ? "" : comment.getContent(), !deleted && comment.getUpdatedAt().isAfter(comment.getCreatedAt()),
			deleted, mine, canWrite && mine, canWrite && mine, canWrite && !deleted && parent == null, replies,
			deleted ? 0 : reactionCount, !deleted && reacted, canWrite && !deleted && !mine && parent == null);
	}

	private static long parseId(String value) {
		try {
			long id = Long.parseLong(value);
			if (id > 0) {
				return id;
			}
		}
		catch (NumberFormatException ignored) {
		}
		throw new BusinessException(CommonErrorCode.INVALID_INPUT_VALUE);
	}

}
