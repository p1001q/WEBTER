package com.webter.domain.review.dto;

import com.webter.global.validation.Clean;
import com.webter.domain.review.entity.ReviewRating;

public record ReviewInput(ReviewRating rate, @Clean String text, Boolean anon) {
}
