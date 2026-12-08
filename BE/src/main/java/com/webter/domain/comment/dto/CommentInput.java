package com.webter.domain.comment.dto;

import com.webter.global.validation.Clean;

public record CommentInput(@Clean String text, Boolean anon, String parentId) {
}
