package com.rollingstone.turfclub.racing.form;

import java.util.ArrayList;
import java.util.List;

import jakarta.validation.Valid;

public class ResultsForm {

    private Long raceVersionNo;

    @Valid
    private List<ResultRowForm> rows = new ArrayList<>();

    public Long getRaceVersionNo() { return raceVersionNo; }
    public void setRaceVersionNo(Long raceVersionNo) { this.raceVersionNo = raceVersionNo; }
    public List<ResultRowForm> getRows() { return rows; }
    public void setRows(List<ResultRowForm> rows) { this.rows = rows; }
}
