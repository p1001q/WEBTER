package com.webter.domain.quality.dto;

import java.time.Instant;
import java.util.List;

public final class QualityDtos {

	private QualityDtos() {
	}

	/** 점수는 0~100, 측정하지 못한 범주는 null(0점이 아니다). */
	public record Scores(Integer performance, Integer accessibility, Integer bestPractices, Integer seo) {
	}

	public record Metric(String id, String label, String value, Integer score) {
	}

	public record Recommendation(String category, String id, String title, String value) {
	}

	/** PageSpeed 응답에서 정리한 상세. DB에는 JSON으로 저장한다. */
	public record Details(String fetchedAt, String lighthouseVersion, String formFactor, String environment,
			List<Metric> metrics, List<Recommendation> recommendations, String detailUrl) {
	}

	/** 한 번의 측정 결과. 실패면 failureCode만 있고 점수·상세는 없다. */
	public record Report(long id, String url, String device, String status, String failureCode, Scores scores,
			Details details, Instant measuredAt, boolean cached) {

		public Report asCached() {
			return new Report(id, url, device, status, failureCode, scores, details, measuredAt, true);
		}

	}

	/** 화면이 처음 열릴 때 받는 상태. available=false면 서버 설정이 없어 측정할 수 없다. */
	public record Overview(boolean available, String url, Report latest, Report lastSuccess, Instant nextAllowedAt,
			int remainingToday) {
	}

}
