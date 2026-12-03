package com.webter.domain.community;

import static org.assertj.core.api.Assertions.assertThat;

import com.webter.IntegrationTest;
import com.webter.domain.community.dto.CommunityInput.Board;
import com.webter.domain.community.dto.CommunityInput.CreatePost;
import com.webter.domain.community.service.CommunityAttachmentService;
import com.webter.domain.community.service.CommunityLaunchService;
import com.webter.domain.community.service.CommunityPostService;
import com.webter.global.exception.BusinessException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

// 동시 요청에서도 DB가 한도·중복을 지키는지 확인한다. 실제 커밋이 필요해 롤백 테스트가 아니며, 만든 회원은 끝나고 지운다.
class CommunityConcurrencyTests extends IntegrationTest {

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	CommunityPostService posts;

	@Autowired
	CommunityAttachmentService attachments;

	@Autowired
	CommunityLaunchService launches;

	final List<UUID> created = new ArrayList<>();

	UUID user(String name) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into users (user_id, username, nickname) values (?, ?, ?)", id,
				name + id.toString().substring(0, 6), "닉" + name);
		created.add(id);
		return id;
	}

	long service(UUID owner, String host) {
		Long policy = jdbc.queryForObject(
				"select policy_document_id from policy_documents where document_type = 'SERVICE_REGISTRATION'", Long.class);
		return jdbc.queryForObject("""
				insert into services (owner_id, name, tagline, service_url, canonical_url, project_type, price_type,
				  registration_policy_id, registration_agreed_at, device_codes)
				values (?, '동시성', '소개', ?, ?, 'TOY', 'FREE', ?, now(), '["PC"]') returning service_id""", Long.class,
				owner, "https://" + host, "https://" + host, policy);
	}

	@AfterEach
	void cleanUp() {
		for (UUID id : created) {
			jdbc.update("delete from users where user_id = ?", id);
		}
		created.clear();
	}

	<T> List<Object> parallel(int n, Callable<T> task) throws Exception {
		ExecutorService pool = Executors.newFixedThreadPool(n);
		CountDownLatch start = new CountDownLatch(1);
		List<Future<Object>> futures = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			futures.add(pool.submit(() -> {
				start.await();
				try {
					return task.call();
				}
				catch (BusinessException ex) {
					return ex.getErrorCode().getCode();
				}
			}));
		}
		start.countDown();
		List<Object> results = new ArrayList<>();
		for (Future<Object> f : futures) {
			results.add(f.get());
		}
		pool.shutdown();
		return results;
	}

	@Test
	void concurrentPostsNeverExceedDailyLimit() throws Exception {
		UUID me = user("cc_poster");
		List<Object> results = parallel(12, () -> posts.create(me, new CreatePost(Board.USER, "동시 글", "본문", List.of(), true, null)));
		long ok = results.stream().filter(r -> !(r instanceof String)).count();
		assertThat(ok).isEqualTo(CommunityPostService.DAILY_LIMIT);
		assertThat(results.stream().filter(r -> "COMMUNITY_409_02".equals(r)).count()).isEqualTo(12 - ok);
		assertThat(jdbc.queryForObject("select count(*) from community_posts where author_id = ?", Long.class, me)).isEqualTo(5L);
	}

	@Test
	void concurrentAttachmentsRespectPerMemberLimitAndDuplicates() throws Exception {
		UUID author = user("cc_author");
		UUID attacher = user("cc_attacher");
		UUID maker = user("cc_maker");
		long post = Long.parseLong(posts.create(author, new CreatePost(Board.USER, "첨부", "", List.of(), true, null)).id());
		List<Long> ids = new ArrayList<>();
		for (int i = 0; i < 6; i++) {
			ids.add(service(maker, "cc-att-" + i + ".example.com"));
		}
		int[] next = { 0 };
		List<Object> results = parallel(6, () -> {
			long serviceId;
			synchronized (next) {
				serviceId = ids.get(next[0]++);
			}
			attachments.attach(attacher, post, serviceId);
			return "ok";
		});
		assertThat(results.stream().filter("ok"::equals).count()).isEqualTo(3);
		assertThat(jdbc.queryForObject("select count(*) from community_post_services where post_id = ?", Long.class, post)).isEqualTo(3L);
		// 같은 서비스를 여러 회원이 동시에 붙여도 한 번만 붙는다
		UUID second = user("cc_attacher2");
		UUID third = user("cc_attacher3");
		long target = ids.get(5);
		List<Object> same = parallel(2, () -> {
			attachments.attach(Math.random() < 0.5 ? second : third, post, target);
			return "ok";
		});
		assertThat(same.stream().filter("ok"::equals).count()).isLessThanOrEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from community_post_services where post_id = ? and service_id = ?", Long.class,
				post, target)).isEqualTo(1L);
	}

	@Test
	void concurrentLaunchSendsOnceAndNeverDuplicatesRecipients() throws Exception {
		UUID author = user("cc_dev");
		UUID s1 = user("cc_sub1");
		UUID s2 = user("cc_sub2");
		long serviceId = service(author, "cc-launch.example.com");
		long post = Long.parseLong(posts.create(author, new CreatePost(Board.DEVELOPER, "출시", "", List.of(), true, null)).id());
		posts.subscribe(s1, post, true);
		posts.subscribe(s2, post, true);
		// 같은 논리의 발송이 동시에 와도 기록은 한 건, 알림은 수신자마다 한 번
		List<Object> same = parallel(4, () -> launches.send(author, post, serviceId, "출시!", 2));
		assertThat(same.stream().filter(r -> r instanceof String).count()).isZero();
		assertThat(jdbc.queryForObject("select count(*) from community_launches where post_id = ?", Long.class, post)).isEqualTo(1L);
		assertThat(jdbc.queryForObject("select count(*) from notifications where notification_type = 'COMMUNITY_LAUNCH' and target_ref_id = ?",
				Long.class, post)).isEqualTo(2L);
		// 다른 메시지로 동시에 재발송하면 거절된다
		List<Object> different = parallel(2, () -> launches.send(author, post, serviceId, "다른 메시지", 2));
		assertThat(different).containsOnly("COMMUNITY_409_09");
	}

}
