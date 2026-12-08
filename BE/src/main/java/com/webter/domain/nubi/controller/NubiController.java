package com.webter.domain.nubi.controller;

import com.webter.domain.nubi.dto.NubiDtos.ChatReply;
import com.webter.domain.nubi.dto.NubiDtos.ChatRequest;
import com.webter.domain.nubi.dto.NubiDtos.Status;
import com.webter.domain.nubi.service.NubiChatService;
import com.webter.global.response.ApiResponse;
import com.webter.global.security.CurrentViewer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 누비 안내 챗봇. 대화 원문은 저장·기록하지 않는다. */
@Tag(name = "누비", description = "누비 안내 챗봇 API")
@RestController
@RequestMapping("/api/nubi")
@RequiredArgsConstructor
public class NubiController {

	private final NubiChatService chat;

	@GetMapping("/status")
	@Operation(operationId = "Nubi_status", summary = "누비 대화 사용 가능 여부와 오늘 남은 횟수",
		description = "로그인 회원 전용. available이 false면 대화만 막고 캐릭터 동작은 그대로 둔다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<Status> status(Authentication auth) {
		return ApiResponse.ok(chat.status(CurrentViewer.require(auth)));
	}

	@PostMapping("/chat")
	@Operation(operationId = "Nubi_chat", summary = "누비에게 질문",
		description = "로그인 회원 전용. AI 응답 생성에 성공했을 때만 오늘 횟수를 차감하고(기본 하루 20회) 연결 오류는 차감하지 않는다. "
				+ "응답 대기 중 같은 회원의 중복 요청은 거절한다. 대화 원문은 서버에 저장하지 않는다.",
		security = @SecurityRequirement(name = "sessionCookie"))
	public ApiResponse<ChatReply> chat(Authentication auth, @Valid @RequestBody ChatRequest request) {
		return ApiResponse.ok(chat.chat(CurrentViewer.require(auth), request));
	}

}
