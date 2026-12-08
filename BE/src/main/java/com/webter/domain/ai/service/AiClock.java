package com.webter.domain.ai.service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import org.springframework.stereotype.Component;

/** AI 한도의 날짜·월 경계(한국 시간). 일일 한도는 매일 0시, 월 예산은 매월 1일 0시에 초기화된다. 시험에서 대체한다. */
@Component
public class AiClock {

	public static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

	public ZonedDateTime now() {
		return ZonedDateTime.now(ZONE);
	}

	public LocalDate today() {
		return now().toLocalDate();
	}

	public String month() {
		return YearMonth.from(now()).toString();
	}

}
