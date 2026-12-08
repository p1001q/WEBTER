package com.webter.domain.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.util.List;

public final class LaunchCheckDtos {

	private LaunchCheckDtos() {
	}

	/** device는 MOBILE·DESKTOP. serviceId는 수정 화면에서만 보낸다(관리 권한 확인용). force는 24시간 캐시를 무시하는 강제 재검사. */
	public record Request(@NotBlank String url, @NotBlank @Pattern(regexp = "MOBILE|DESKTOP") String device,
			Boolean force, Long serviceId) {

		public boolean forced() {
			return Boolean.TRUE.equals(force);
		}

	}

	/** 점수는 0~100, 측정하지 못한 범주는 null. */
	public record Scores(Integer performance, Integer accessibility, Integer bestPractices, Integer seo) {
	}

	public record Metric(String id, String label, String value, Integer score) {
	}

	public record Recommendation(String category, String id, String title, String value) {
	}

	/**
	 * 진단 결과. fetchedAt은 Lighthouse 측정 시각, source는 출처, formFactor·environment는 측정 환경이다.
	 * cached가 true면 24시간 임시 캐시 결과이고 cachedAt이 그 측정 결과를 저장한 시각이다. 영구 저장하지 않는다.
	 */
	public record Result(String url, String device, String fetchedAt, String lighthouseVersion, String formFactor,
			String environment, Scores scores, List<Metric> metrics, List<Recommendation> recommendations,
			String detailUrl, String source, boolean cached, String cachedAt) {

		public Result asCached(String when) {
			return new Result(url, device, fetchedAt, lighthouseVersion, formFactor, environment, scores, metrics,
					recommendations, detailUrl, source, true, when);
		}

	}

}
