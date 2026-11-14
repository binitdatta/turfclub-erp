package com.rollingstone.turfclub.horse.form;

import java.time.LocalDate;
import java.util.Locale;
import java.util.Objects;

import org.springframework.format.annotation.DateTimeFormat;

import com.rollingstone.turfclub.horse.domain.Horse;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class HorseForm {

    private Long id;
    private Long versionNo;

    @NotBlank
    @Size(max = 50)
    @Pattern(regexp = "^[A-Z0-9][A-Z0-9-/]*$", message = "Letters, digits, '-' and '/' only, e.g. RSTC-H-0005")
    private String registrationNo;

    @NotBlank
    @Size(max = 160)
    private String registeredName;

    @PastOrPresent(message = "Foaling date cannot be in the future")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate birthDate;

    @NotBlank(message = "Select the sex")
    private String sex;

    @NotBlank(message = "Select the breed")
    @Size(max = 80)
    private String breed;

    @Size(max = 50)
    private String color;

    @Pattern(regexp = "^([A-Z]{2})?$", message = "2-letter ISO country code")
    private String countryOfBirth;

    private Long sireId;
    private Long damId;

    @AssertTrue(message = "Sire and dam must be different horses")
    public boolean isParentsDifferent() {
        return sireId == null || damId == null || !Objects.equals(sireId, damId);
    }

    public static HorseForm from(Horse h) {
        HorseForm f = new HorseForm();
        f.id = h.getId();
        f.versionNo = h.getVersionNo();
        f.registrationNo = h.getRegistrationNo();
        f.registeredName = h.getRegisteredName();
        f.birthDate = h.getBirthDate();
        f.sex = h.getSex();
        f.breed = h.getBreed();
        f.color = h.getColor();
        f.countryOfBirth = h.getCountryOfBirth();
        f.sireId = h.getSire() == null ? null : h.getSire().getId();
        f.damId = h.getDam() == null ? null : h.getDam().getId();
        return f;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getVersionNo() { return versionNo; }
    public void setVersionNo(Long versionNo) { this.versionNo = versionNo; }
    public String getRegistrationNo() { return registrationNo; }
    public void setRegistrationNo(String registrationNo) { this.registrationNo = registrationNo == null ? null : registrationNo.trim().toUpperCase(Locale.ROOT); }
    public String getRegisteredName() { return registeredName; }
    public void setRegisteredName(String registeredName) { this.registeredName = registeredName; }
    public LocalDate getBirthDate() { return birthDate; }
    public void setBirthDate(LocalDate birthDate) { this.birthDate = birthDate; }
    public String getSex() { return sex; }
    public void setSex(String sex) { this.sex = sex; }
    public String getBreed() { return breed; }
    public void setBreed(String breed) { this.breed = breed; }
    public String getColor() { return color; }
    public void setColor(String color) { this.color = color; }
    public String getCountryOfBirth() { return countryOfBirth; }
    public void setCountryOfBirth(String countryOfBirth) { this.countryOfBirth = countryOfBirth; }
    public Long getSireId() { return sireId; }
    public void setSireId(Long sireId) { this.sireId = sireId; }
    public Long getDamId() { return damId; }
    public void setDamId(Long damId) { this.damId = damId; }
}
