package com.rollingstone.turfclub.racing.form;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

/** New runner. Trainer left empty = the horse's trainer on race day; jockey may be named later (before declaration). */
public class EntryForm {

    @NotNull(message = "Select the horse")
    private Long horseId;

    private Long jockeyPartyId;

    private Long trainerPartyId;

    @DecimalMin(value = "45.00", message = "At least 45 kg")
    @DecimalMax(value = "75.00", message = "At most 75 kg")
    @Digits(integer = 3, fraction = 2)
    private BigDecimal carriedWeightKg;

    public Long getHorseId() { return horseId; }
    public void setHorseId(Long horseId) { this.horseId = horseId; }
    public Long getJockeyPartyId() { return jockeyPartyId; }
    public void setJockeyPartyId(Long jockeyPartyId) { this.jockeyPartyId = jockeyPartyId; }
    public Long getTrainerPartyId() { return trainerPartyId; }
    public void setTrainerPartyId(Long trainerPartyId) { this.trainerPartyId = trainerPartyId; }
    public BigDecimal getCarriedWeightKg() { return carriedWeightKg; }
    public void setCarriedWeightKg(BigDecimal carriedWeightKg) { this.carriedWeightKg = carriedWeightKg; }
}
