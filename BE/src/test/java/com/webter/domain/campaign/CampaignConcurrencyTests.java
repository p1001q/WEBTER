package com.webter.domain.campaign;

import static org.assertj.core.api.Assertions.assertThat;

import com.webter.IntegrationTest;
import com.webter.domain.campaign.dto.CampaignDtos.Create;
import com.webter.domain.campaign.service.CampaignService;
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

// 같은 자산에 캠페인을 동시에 만들어도 한도(20)를 넘지 않는지 확인한다. 실제 커밋이 필요해 만든 데이터는 끝나고 지운다.
class CampaignConcurrencyTests extends IntegrationTest {

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	CampaignService campaigns;

	UUID owner;

	long service;

	@AfterEach
	void cleanUp() {
		if (owner != null) {
			jdbc.update("delete from services where owner_id = ?", owner);
			jdbc.update("delete from users where user_id = ?", owner);
		}
	}

	@Test
	void concurrentCampaignCreationNeverExceedsPerAssetLimit() throws Exception {
		owner = UUID.randomUUID();
		jdbc.update("insert into users (user_id, username, nickname) values (?, ?, ?)", owner,
				"cc_camp" + owner.toString().substring(0, 6), "닉캠페인");
		Long policy = jdbc.queryForObject(
				"select policy_document_id from policy_documents where document_type = 'SERVICE_REGISTRATION'", Long.class);
		String host = "https://cc-camp-" + owner.toString().substring(0, 8) + ".example.com";
		service = jdbc.queryForObject("""
				insert into services (owner_id, name, tagline, service_url, canonical_url, project_type, price_type,
				  registration_policy_id, registration_agreed_at, device_codes)
				values (?, '동시성', '소개', ?, ?, 'TOY', 'FREE', ?, now(), '["PC"]') returning service_id""", Long.class,
				owner, host, host, policy);
		int tries = CampaignService.LIMIT_PER_ASSET + 8;
		ExecutorService pool = Executors.newFixedThreadPool(tries);
		CountDownLatch start = new CountDownLatch(1);
		List<Future<Boolean>> futures = new ArrayList<>();
		for (int i = 0; i < tries; i++) {
			int n = i;
			futures.add(pool.submit(() -> {
				start.await();
				try {
					campaigns.create(owner, new Create("SERVICE", Long.toString(service), "동시 " + n, "SNS", null));
					return true;
				}
				catch (BusinessException ex) {
					return false;
				}
			}));
		}
		start.countDown();
		int created = 0;
		for (Future<Boolean> f : futures) {
			if (f.get()) {
				created++;
			}
		}
		pool.shutdown();
		assertThat(created).isEqualTo(CampaignService.LIMIT_PER_ASSET);
		assertThat(jdbc.queryForObject("select count(*) from campaigns where service_id = ?", Long.class, service))
			.isEqualTo((long) CampaignService.LIMIT_PER_ASSET);
		// 한 캠페인에 링크·QR 코드가 정확히 하나씩 있다
		assertThat(jdbc.queryForObject("""
				select count(*) from short_links l join campaigns c on c.campaign_id = l.campaign_id where c.service_id = ?""",
				Long.class, service)).isEqualTo(2L * CampaignService.LIMIT_PER_ASSET);
	}

}
