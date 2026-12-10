package com.webter.domain.community;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.webter.IntegrationTest;
import com.webter.domain.community.dto.CommunityInput.Board;
import com.webter.domain.community.dto.CommunityInput.CreatePost;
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
import org.springframework.test.context.TestPropertySource;

// 게시글 등록 간격(도배 방지)을 켠 상태로 확인한다. 실제 커밋이 필요해 롤백 테스트가 아니며, 만든 회원은 끝나고 지운다.
@TestPropertySource(properties = "app.community.post-cooldown-seconds=180")
class CommunityPostCooldownTests extends IntegrationTest {

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	CommunityPostService posts;

	final List<UUID> created = new ArrayList<>();

	UUID user(String name) {
		UUID id = UUID.randomUUID();
		jdbc.update("insert into users (user_id, username, nickname) values (?, ?, ?)", id,
				name + id.toString().substring(0, 6), "닉" + name);
		created.add(id);
		return id;
	}

	@AfterEach
	void cleanUp() {
		for (UUID id : created) {
			jdbc.update("delete from community_posts where author_id = ?", id);
			jdbc.update("delete from users where user_id = ?", id);
		}
		created.clear();
	}

	CreatePost post(String title) {
		return new CreatePost(Board.USER, title, "본문", List.of(), true, null, null);
	}

	@Test
	void secondPostInsideTheIntervalIsRejectedAndOthersAreUnaffected() {
		UUID me = user("cd_a");
		UUID other = user("cd_b");
		posts.create(me, post("첫 글"));
		assertThatThrownBy(() -> posts.create(me, post("바로 또")))
			.isInstanceOfSatisfying(BusinessException.class,
					e -> assertThat(e.getErrorCode().getCode()).isEqualTo("COMMUNITY_429_01"));
		// 다른 회원은 영향이 없다
		posts.create(other, post("다른 회원"));
		// 간격이 지나면 다시 올릴 수 있다
		jdbc.update("update community_post_cooldown set last_posted_at = now() - interval '181 seconds' where user_id = ?", me);
		posts.create(me, post("간격 뒤"));
		assertThat(jdbc.queryForObject("select count(*) from community_posts where author_id = ?", Long.class, me)).isEqualTo(2L);
	}

	@Test
	void deletingAPostDoesNotResetTheInterval() {
		UUID me = user("cd_c");
		long id = Long.parseLong(posts.create(me, post("지울 글")).id());
		jdbc.update("delete from community_posts where post_id = ?", id);
		assertThatThrownBy(() -> posts.create(me, post("삭제 후 재등록"))).isInstanceOf(BusinessException.class);
	}

	@Test
	void concurrentPostsOnlyOneSucceeds() throws Exception {
		UUID me = user("cd_d");
		ExecutorService pool = Executors.newFixedThreadPool(8);
		CountDownLatch start = new CountDownLatch(1);
		List<Future<Boolean>> futures = new ArrayList<>();
		for (int i = 0; i < 8; i++) {
			Callable<Boolean> task = () -> {
				start.await();
				try {
					posts.create(me, post("동시 글"));
					return true;
				}
				catch (BusinessException ex) {
					return false;
				}
			};
			futures.add(pool.submit(task));
		}
		start.countDown();
		long ok = 0;
		for (Future<Boolean> f : futures) {
			if (f.get()) {
				ok++;
			}
		}
		pool.shutdown();
		assertThat(ok).isEqualTo(1);
	}

}
