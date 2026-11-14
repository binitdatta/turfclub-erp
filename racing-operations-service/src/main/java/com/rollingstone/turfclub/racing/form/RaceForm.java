package com.rollingstone.turfclub.racing.form;

import java.math.BigDecimal;
import java.time.LocalTime;

import org.springframework.format.annotation.DateTimeFormat;

import com.rollingstone.turfclub.racing.domain.Race;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public class RaceForm {

    private Long id;
    private Long versionNo;

    @NotBlank
    @Size(max = 200)
    private String raceName;

    /** Venue local time, e.g. 13:35. */
    @NotNull(message = "Enter the start time")
    @DateTimeFormat(pattern = "HH:mm")
    private LocalTime startTime;

    @NotNull
    @Min(value = 800, message = "At least 800 m")
    @Max(value = 5000, message = "At most 5000 m")
    private Integer distanceM;

    @NotBlank(message = "Select the surface")
    private String surface;

    @NotNull
    @DecimalMin(value = "0.00")
    @Digits(integer = 16, fraction = 2)
    private BigDecimal purseAmount = BigDecimal.ZERO;

    public static RaceForm from(Race r) {
        RaceForm f = new RaceForm();
        f.id = r.getId();
        f.versionNo = r.getVersionNo();
        f.raceName = r.getRaceName();
        f.startTime = r.getScheduledStart().toLocalTime();
        f.distanceM = r.getDistanceM();
        f.surface = r.getSurface();
        f.purseAmount = r.getPurseAmount();
        return f;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public String getRaceName() { return raceName; }
    public void setRaceName(String raceName) { this.raceName = raceName; }
    public LocalTime getStartTime() { return startTime; }
    public void setStartTime(LocalTime startTime) { this.startTime = startTime; }
    public Integer getDistanceM() { return distanceM; }
    public void setDistanceM(Integer distanceM) { this.distanceM = distanceM; }
    public String getSurface() { return surface; }
    public void setSurface(String surface) { this.surface = surface; }
    public BigDecimal getPurseAmount() { return purseAmount; }
    public void setPurseAmount(BigDecimal purseAmount) { this.purseAmount = purseAmount; }
}
