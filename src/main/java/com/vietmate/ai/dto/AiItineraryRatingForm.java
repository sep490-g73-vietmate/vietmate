package com.vietmate.ai.dto;

public class AiItineraryRatingForm {

    private int overallStars = 5;
    private int routeStars = 5;
    private int budgetStars = 5;
    private int interestStars = 5;
    private String feedbackTags;
    private String comment;

    public int getOverallStars() { return overallStars; }
    public void setOverallStars(int overallStars) { this.overallStars = overallStars; }
    public int getRouteStars() { return routeStars; }
    public void setRouteStars(int routeStars) { this.routeStars = routeStars; }
    public int getBudgetStars() { return budgetStars; }
    public void setBudgetStars(int budgetStars) { this.budgetStars = budgetStars; }
    public int getInterestStars() { return interestStars; }
    public void setInterestStars(int interestStars) { this.interestStars = interestStars; }
    public String getFeedbackTags() { return feedbackTags; }
    public void setFeedbackTags(String feedbackTags) { this.feedbackTags = feedbackTags; }
    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }
}
