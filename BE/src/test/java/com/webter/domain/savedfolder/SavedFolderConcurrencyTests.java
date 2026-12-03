package com.webter.domain.savedfolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.webter.IntegrationTest;
import com.webter.domain.user.entity.User;
import com.webter.domain.user.repository.UserRepository;
import com.webter.global.security.SessionPrincipal;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

// 동시 요청에서도 폴더 100개·같은 이름 중복 불가가 지켜지는지 본다. 트랜잭션 없이 실제로 커밋하므로 끝에 직접 지운다.
class SavedFolderConcurrencyTests extends IntegrationTest {

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	UserRepository users;

	final List<UUID> created = new ArrayList<>();

	@AfterEach
	void cleanUp() {
		for (UUID id : created) {
			jdbc.update("delete from users where user_id = ?", id);
		}
	}

	User user(String name) {
		User u = users.save(User.builder().username(name).nickname("닉네임_" + name).build());
		created.add(u.getId());
		return u;
	}

	int createFolder(User u, String body) throws Exception {
		return mvc.perform(post("/api/users/me/folders")
			.with(authentication(UsernamePasswordAuthenticationToken.authenticated(new SessionPrincipal.Member(u.getId()), null,
					List.of(new SimpleGrantedAuthority("ROLE_USER")))))
			.with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content(body)).andReturn().getResponse().getStatus();
	}

	List<Integer> race(int threads, java.util.function.IntFunction<Integer> call) throws Exception {
		ExecutorService pool = Executors.newFixedThreadPool(threads);
		CountDownLatch start = new CountDownLatch(1);
		List<Future<Integer>> futures = new ArrayList<>();
		for (int i = 0; i < threads; i++) {
			int n = i;
			futures.add(pool.submit(() -> {
				start.await();
				return call.apply(n);
			}));
		}
		start.countDown();
		List<Integer> statuses = new ArrayList<>();
		for (Future<Integer> f : futures) {
			statuses.add(f.get());
		}
		pool.shutdown();
		return statuses;
	}

	@Test
	void concurrentCreatesNeverExceedHundredFolders() throws Exception {
		User u = user("pfc_limit");
		for (int i = 0; i < 90; i++) {
			jdbc.update("insert into saved_folders (user_id, name, position) values (?, ?, ?)", u.getId(), "f" + i, i);
		}
		List<Integer> statuses = race(25, n -> {
			try {
				return createFolder(u, "{\"name\":\"동시 " + n + "\"}");
			}
			catch (Exception e) {
				throw new IllegalStateException(e);
			}
		});
		assertThat(statuses.stream().filter(s -> s == 201).count()).isEqualTo(10);
		assertThat(statuses.stream().filter(s -> s == 409).count()).isEqualTo(15);
		assertThat(jdbc.queryForObject("select count(*) from saved_folders where user_id = ?", Long.class, u.getId())).isEqualTo(100);
	}

	@Test
	void concurrentSameNameCreatesOnlyOnce() throws Exception {
		User u = user("pfc_name");
		List<Integer> statuses = race(12, n -> {
			try {
				return createFolder(u, "{\"name\":\"같은 이름\"}");
			}
			catch (Exception e) {
				throw new IllegalStateException(e);
			}
		});
		assertThat(statuses.stream().filter(s -> s == 201).count()).isEqualTo(1);
		assertThat(statuses.stream().filter(s -> s == 409).count()).isEqualTo(11);
		assertThat(jdbc.queryForObject("select count(*) from saved_folders where user_id = ?", Long.class, u.getId())).isEqualTo(1);
	}

	@Test
	void concurrentChildCreatesRespectDepthAndNeverExceedThreeLevels() throws Exception {
		User u = user("pfc_depth");
		long root = Long.parseLong(String.valueOf(jdbc.queryForObject(
				"insert into saved_folders (user_id, name) values (?, 'r') returning folder_id", Long.class, u.getId())));
		long mid = jdbc.queryForObject("insert into saved_folders (user_id, parent_id, name, depth) values (?, ?, 'm', 2) returning folder_id",
				Long.class, u.getId(), root);
		List<Integer> statuses = race(10, n -> {
			try {
				return createFolder(u, "{\"parentId\":" + mid + ",\"name\":\"깊이 " + n + "\"}");
			}
			catch (Exception e) {
				throw new IllegalStateException(e);
			}
		});
		assertThat(statuses.stream().filter(s -> s == 201).count()).isEqualTo(10);
		assertThat(jdbc.queryForObject("select max(depth) from saved_folders where user_id = ?", Integer.class, u.getId())).isEqualTo(3);
		// 3단계 폴더 아래에는 더 만들 수 없다
		long leaf = jdbc.queryForObject("select min(folder_id) from saved_folders where user_id = ? and depth = 3", Long.class, u.getId());
		List<Integer> over = race(5, n -> {
			try {
				return createFolder(u, "{\"parentId\":" + leaf + ",\"name\":\"넷째 " + n + "\"}");
			}
			catch (Exception e) {
				throw new IllegalStateException(e);
			}
		});
		assertThat(over).allMatch(s -> s == 400);
	}

}
