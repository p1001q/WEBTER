package com.webter.domain.webservice;

import static org.assertj.core.api.Assertions.assertThat;

import com.webter.domain.webservice.dto.ScorePeriod;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ScorePeriodTests {

	@Test
	void dayStartsAtMidnightInSeoulNotRolling24Hours() {
		// 2026-12-02 13:00 KST = 04:00 UTC → 같은 날 KST 0시는 2026-12-01T15:00:00Z
		Instant now = Instant.parse("2026-12-02T04:00:00Z");
		assertThat(ScorePeriod.DAY.since(now)).isEqualTo(Instant.parse("2026-12-01T15:00:00Z"));
		// KST 자정 직후에는 직전 몇 분만 포함한다
		assertThat(ScorePeriod.DAY.since(Instant.parse("2026-12-01T15:05:00Z")))
			.isEqualTo(Instant.parse("2026-12-01T15:00:00Z"));
		assertThat(ScorePeriod.WEEK.since(now)).isEqualTo(now.minusSeconds(7 * 24 * 3600));
	}

}
