package com.rollingstone.turfclub.prizes.form;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** Prize schedule of a race: amount per finishing position; a blank amount removes the line. */
public class ScheduleForm {

    public static class Line {
        private Integer position;
        private BigDecimal amount;

        public Line() {
        }

        public Line(Integer position, BigDecimal amount) {
            this.position = position;
            this.amount = amount;
        }

        public Integer getPosition() { return position; }
        public void setPosition(Integer position) { this.position = position; }
        public BigDecimal getAmount() { return amount; }
        public void setAmount(BigDecimal amount) { this.amount = amount; }
    }

    private String currency = "USD";
    private List<Line> lines = new ArrayList<>();

    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public List<Line> getLines() { return lines; }
    public void setLines(List<Line> lines) { this.lines = lines; }
}
