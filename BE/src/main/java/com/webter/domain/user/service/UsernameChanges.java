package com.webter.domain.user.service;

import com.webter.domain.user.entity.UsernameChange;
import com.webter.domain.user.repository.UsernameChangeRepository;
import com.webter.domain.user.validation.PublicIdPolicy;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 회원 공개 아이디의 변경 이력과 남은 변경 횟수(서버 시간 기준) */
@Service
@RequiredArgsConstructor
public class UsernameChanges {

	private final UsernameChangeRepository changes;

	@Transactional(readOnly = true)
	public PublicIdPolicy.ChangeStatus statusOf(UUID userId) {
		Instant now = Instant.now();
		List<Instant> recent = changes
			.findByUserIdAndChangedAtAfterOrderByChangedAtAsc(userId, now.minus(PublicIdPolicy.CHANGE_WINDOW))
			.stream()
			.map(UsernameChange::getChangedAt)
			.toList();
		return PublicIdPolicy.changeStatus(recent, now);
	}

	@Transactional
	public void record(UUID userId, String oldUsername, String newUsername) {
		changes.save(new UsernameChange(userId, oldUsername, newUsername, Instant.now()));
	}

}
