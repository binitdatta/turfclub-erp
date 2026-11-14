package com.rollingstone.turfclub.racing.form;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** One runner's result as typed by the judge: position, time "1:12.345" (or seconds "72.345"), DQ flag, notes. */
public class ResultRowForm {

    private Long entryId;
    private String horse;
    private Integer saddlecloth;

    @Min(value = 1, message = "Positions start at 1")
    @Max(value = 40)
    private Integer finishPosition;

    @Pattern(regexp = "^$|^(\\d{1,2}:)?\\d{1,3}(\\.\\d{1,3})?$", message = "Time as m:ss.SSS, e.g. 1:12.345")
    private String finishTime;

    private boolean disqualified;

    @Size(max = 4000)
    private String stewardNotes;

    public Long getEntryId() { return entryId; }
    public void setEntryId(Long entryId) { this.entryId = entryId; }
    public String getHorse() { return horse; }
    public void setHorse(String horse) { this.horse = horse; }
    public Integer getSaddlecloth() { return saddlecloth; }
    public void setSaddlecloth(Integer saddlecloth) { this.saddlecloth = saddlecloth; }
    public Integer getFinishPosition() { return finishPosition; }
    public void setFinishPosition(Integer finishPosition) { this.finishPosition = finishPosition; }
    public String getFinishTime() { return finishTime; }
    public void setFinishTime(String finishTime) { this.finishTime = finishTime; }
    public boolean isDisqualified() { return disqualified; }
    public void setDisqualified(boolean disqualified) { this.disqualified = disqualified; }
    public String getStewardNotes() { return stewardNotes; }
    public void setStewardNotes(String stewardNotes) { this.stewardNotes = stewardNotes; }

    /** "1:12.345" / "72.345" / "72" -> milliseconds; null when blank. */
    public Integer finishTimeMs() {
        if (finishTime == null || finishTime.isBlank()) {
            return null;
        }
        String t = finishTime.trim();
        int minutes = 0;
        if (t.contains(":")) {
            minutes = Integer.parseInt(t.substring(0, t.indexOf(':')));
            t = t.substring(t.indexOf(':') + 1);
        }
        String[] parts = t.split("\\.");
        int seconds = Integer.parseInt(parts[0]);
        int millis = 0;
        if (parts.length > 1) {
            String frac = (parts[1] + "00").substring(0, 3);
            millis = Integer.parseInt(frac);
        }
        return minutes * 60000 + seconds * 1000 + millis;
    }
}
