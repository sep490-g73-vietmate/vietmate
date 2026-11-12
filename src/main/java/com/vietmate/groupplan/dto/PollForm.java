package com.vietmate.groupplan.dto;

import java.util.ArrayList;
import java.util.List;

/**
 * Create / edit poll form (SCR-28, UC072, UC073). The rules (MSG02, MSG03, DR-33) are checked in PollService
 * so that the page and the tests share them; blank option rows are ignored.
 */
public class PollForm {

    private String question;
    private List<String> options = new ArrayList<>(List.of("", ""));

    public PollForm() {
    }

    public PollForm(String question, List<String> options) {
        this.question = question;
        this.options = options == null ? new ArrayList<>() : new ArrayList<>(options);
    }

    public String getQuestion() { return question; }
    public void setQuestion(String question) { this.question = question; }
    public List<String> getOptions() { return options; }
    public void setOptions(List<String> options) { this.options = options; }
}
