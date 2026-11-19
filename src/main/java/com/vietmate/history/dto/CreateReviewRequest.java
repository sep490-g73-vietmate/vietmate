package com.vietmate.history.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public class CreateReviewRequest {

    @NotNull(message = "{history.review.reviewee.required}")
    private Long revieweeId;

    @NotNull(message = "{history.review.rating.required}")
    @Min(value = 1, message = "{history.review.rating.range}")
    @Max(value = 5, message = "{history.review.rating.range}")
    private Byte rating;

    @Min(value = 1, message = "{history.review.criteria.range}")
    @Max(value = 5, message = "{history.review.criteria.range}")
    private Byte criteriaScore;

    @Size(max = 1000, message = "{history.review.comment.max}")
    private String comment;

    public CreateReviewRequest() {
    }

    public CreateReviewRequest(Long revieweeId, Byte rating, Byte criteriaScore, String comment) {
        this.revieweeId = revieweeId;
        this.rating = rating;
        this.criteriaScore = criteriaScore;
        this.comment = comment;
    }

    public Long getRevieweeId() {
        return revieweeId;
    }

    public void setRevieweeId(Long revieweeId) {
        this.revieweeId = revieweeId;
    }

    public Byte getRating() {
        return rating;
    }

    public void setRating(Byte rating) {
        this.rating = rating;
    }

    public Byte getCriteriaScore() {
        return criteriaScore;
    }

    public void setCriteriaScore(Byte criteriaScore) {
        this.criteriaScore = criteriaScore;
    }

    public String getComment() {
        return comment;
    }

    public void setComment(String comment) {
        this.comment = comment;
    }
}
