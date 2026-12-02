package com.webter.domain.user.repository;

import com.webter.domain.user.entity.UsernameChange;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UsernameChangeRepository extends JpaRepository<UsernameChange, Long> {

	List<UsernameChange> findByUserIdAndChangedAtAfterOrderByChangedAtAsc(UUID userId, Instant since);

}
