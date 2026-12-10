package com.webter.domain.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

public final class AutofillDtos {

	private AutofillDtos() {
	}

	/**
	 * 배포 URL은 필수이고 설명 글·MD 파일 내용·공개 GitHub 저장소 주소는 선택이다(MD 파일은 브라우저가 글로 읽어 보낸다).
	 * serviceId는 수정 화면에서만 보낸다. force는 24시간 결과 재사용을 건너뛰는 강제 재분석이다.
	 */
	public record Request(@NotBlank @Size(max = 2000) String url, @Size(max = 3000) String description,
			@Size(max = 30000) String markdown, @Size(max = 300) String githubUrl, Boolean force, Long serviceId) {

		public boolean forced() {
			return Boolean.TRUE.equals(force);
		}

	}

	/** 확인할 수 있는 항목만 채워지고 알 수 없는 항목은 빈 문자열·빈 목록이다. */
	public record Result(String name, String tagline, String description, List<String> categories,
			List<String> tags, List<ImageCandidate> images, Sources sources, List<String> notices, boolean cached,
			String cachedAt, Readiness readiness) {

		public Result withReadiness(Readiness r) {
			return new Result(name, tagline, description, categories, tags, images, sources, notices, cached,
					cachedAt, r);
		}

		public Result asCached(String when) {
			return new Result(name, tagline, description, categories, tags, images, sources, notices, true, when,
					readiness);
		}

	}

	/**
	 * 배포 링크의 페이지가 소개 정보를 얼마나 잘 갖췄는지(0~100). 배포 페이지만 보고 매기며, 점수가 높을수록 자동 채우기가
	 * 더 정확해진다. 페이지를 읽지 못하면 응답에 없다(null). missing은 부족한 항목 이름이다.
	 */
	public record Readiness(int score, List<String> missing) {
	}

	/** OG 대표 이미지 후보. 선택하면 서버가 안전하게 가져와 양식에 반영한다. */
	public record ImageCandidate(String url) {
	}

	/** 분석에 쓴 자료 구분(내용은 담지 않는다). */
	public record Sources(boolean page, boolean github, boolean text, boolean markdown) {
	}

	public record ImageRequest(@NotBlank @Size(max = 2000) String url, Long serviceId) {
	}

	/** data 주소로 돌려 줘 기존 이미지 선택 흐름(제출 시 업로드)에 그대로 넣는다. */
	public record ImageResult(String dataUrl, String contentType) {
	}

}
