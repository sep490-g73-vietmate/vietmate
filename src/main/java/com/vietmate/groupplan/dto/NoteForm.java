package com.vietmate.groupplan.dto;

/** Add / edit group note form (SCR-29, UC078, UC079). The rules are checked in GroupNoteService. */
public class NoteForm {

    private String title;
    private String content;

    public NoteForm() {
    }

    public NoteForm(String title, String content) {
        this.title = title;
        this.content = content;
    }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
}
