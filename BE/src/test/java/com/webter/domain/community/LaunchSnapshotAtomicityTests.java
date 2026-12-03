package com.webter.domain.community;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

import com.webter.IntegrationTest;
import com.webter.domain.community.service.CommunityLaunchService;
import com.webter.domain.notification.service.NotificationDispatcher;
import com.webter.global.exception.BusinessException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

// 출시 알림 발송 기록과 출시 당시 집계 스냅샷이 한 트랜잭션으로 저장되는지(실패 시 둘 다 없음), 동시·재시도에도 한 번만 남는지 확인한다.
// 실제 커밋이 필요해 롤백 테스트가 아니며, 만든 회원은 끝나고 지운다.
class LaunchSnapshotAtomicityTests extends IntegrationTest {

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	CommunityLaunchService launches;

	@MockitoSpyBean
	NotificationDispatcher dispatcher;

	final List<UUID> created = new ArrayList<>();

	UUID user(String name) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into users (user_id, username, nickname) values (?, ?, ?)", id, name + id.toString().substring(0, 6), "닉" + name);
		created.add(id);
		return id;
	}

	long service(UUID owner, String host) {
		Long policy = jdbc.queryForObject("select policy_document_id from policy_documents where document_type = 'SERVICE_REGISTRATION'",
				Long.class);
		return jdbc.queryForObject("""
				insert into services (owner_id, name, tagline, service_url, canonical_url, project_type, price_type,
				  registration_policy_id, registration_agreed_at, device_codes)
				values (?, '스냅샷', '소개', ?, ?, 'TOY', 'FREE', ?, now(), '["PC"]') returning service_id""", Long.class, owner,
				"https://" + host, "https://" + host, policy);
	}

	/** 투표 3(YES·CONDITIONAL·NO)·신청 3·공개 의견 2·숨김 의견 1이 있는 개발자 글 */
	long post(UUID author, List<UUID> fans) {
		long id = jdbc.queryForObject("insert into community_posts (board, author_id, title) values ('DEVELOPER', ?, '출시 글') returning post_id",
				Long.class, author);
		String[] choices = { "YES", "CONDITIONAL", "NO" };
		for (int i = 0; i < 3; i++) {
			jdbc.update("insert into community_votes (post_id, user_id, choice) values (?, ?, ?)", id, fans.get(i), choices[i]);
			jdbc.update("insert into community_launch_subscriptions (post_id, user_id) values (?, ?)", id, fans.get(i));
		}
		jdbc.update("insert into community_opinions (post_id, author_id, content) values (?, ?, '의견1')", id, fans.get(0));
		jdbc.update("insert into community_opinions (post_id, author_id, content) values (?, ?, '의견2')", id, fans.get(1));
		jdbc.update("insert into community_opinions (post_id, author_id, content, visibility_status) values (?, ?, '숨김', 'HIDDEN')", id,
				fans.get(2));
		return id;
	}

	@AfterEach
	void cleanUp() {
		reset(dispatcher);
		for (UUID id : created) {
			jdbc.update("delete from users where user_id = ?", id);
		}
		created.clear();
	}

	@Test
	void failureWhileDispatchingLeavesNeitherLaunchRecordNorSnapshotAndRetryThenSucceeds() {
		UUID author = user("ls_author");
		List<UUID> fans = List.of(user("ls_f1"), user("ls_f2"), user("ls_f3"));
		long service = service(author, "ls-atomic.example.com");
		long post = post(author, fans);
		doThrow(new IllegalStateException("dispatch failed")).when(dispatcher).dispatch(any(NotificationDispatcher.Event.class), anyCollection());
		assertThatThrownBy(() -> launches.send(author, post, service, "출시", 3)).isInstanceOf(IllegalStateException.class);
		assertThat(jdbc.queryForObject("select count(*) from community_launches where post_id = ?", Long.class, post)).isZero();
		assertThat(jdbc.queryForObject("select count(*) from community_launch_snapshots where post_id = ?", Long.class, post)).isZero();
		// 실패 뒤 다시 보내면 처음 한 번의 발송으로 기록된다
		reset(dispatcher);
		launches.send(author, post, service, "출시", 3);
		var snap = jdbc.queryForMap("select * from community_launch_snapshots where post_id = ?", post);
		assertThat(snap).containsEntry("voter_count", 3).containsEntry("yes_count", 1).containsEntry("conditional_count", 1)
			.containsEntry("no_count", 1).containsEntry("subscriber_count", 3).containsEntry("opinion_count", 2);
	}

	@Test
	void concurrentSendsKeepExactlyOneSnapshotWithTheValuesOfTheFirstSend() throws Exception {
		UUID author = user("ls_author2");
		List<UUID> fans = List.of(user("ls_g1"), user("ls_g2"), user("ls_g3"));
		long service = service(author, "ls-parallel.example.com");
		long post = post(author, fans);
		ExecutorService pool = Executors.newFixedThreadPool(6);
		CountDownLatch start = new CountDownLatch(1);
		List<Future<Object>> futures = new ArrayList<>();
		for (int i = 0; i < 6; i++) {
			futures.add(pool.submit(() -> {
				start.await();
				try {
					return launches.send(author, post, service, "동시 출시", 3);
				}
				catch (BusinessException e) {
					return e.getErrorCode().getCode();
				}
			}));
		}
		start.countDown();
		for (Future<Object> f : futures) {
			f.get();
		}
		pool.shutdown();
		assertThat(jdbc.queryForObject("select count(*) from community_launches where post_id = ?", Long.class, post)).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from community_launch_snapshots where post_id = ?", Long.class, post)).isEqualTo(1);
		// 늦은 재시도 전에 집계가 바뀌어도 스냅샷은 변하지 않는다
		jdbc.update("delete from community_votes where post_id = ?", post);
		launches.send(author, post, service, "동시 출시", 3);
		assertThat(jdbc.queryForObject("select voter_count from community_launch_snapshots where post_id = ?", Integer.class, post)).isEqualTo(3);
	}

}
