package com.rollingstone.turfclub.common.lookup;

import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Read-only view of racing_operations.race_entry (ticket selections, prize awards). */
@Entity(name = "RaceEntryRef")
@Immutable
@Table(name = "race_entry", catalog = "racing_operations")
public class RaceEntryRef {

    @Id
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "race_id")
    private RaceRef race;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "horse_id")
    private HorseRef horse;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "jockey_party_id")
    private PartyRef jockey;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "trainer_party_id")
    private PartyRef trainer;

    @Column(name = "saddlecloth_no")
    private Short saddleclothNo;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "status")
    private String status;

    protected RaceEntryRef() {
    }

    public boolean isScratched() {
        return "SCRATCHED".equals(status);
    }

    /** "3 Thunder Road" (saddlecloth and horse) */
    public String getLabel() {
        String name = horse == null ? "#" + id : horse.getRegisteredName();
        return saddleclothNo == null ? name : saddleclothNo + " " + name;
    }

    public Long getId() { return id; }
    public RaceRef getRace() { return race; }
    public HorseRef getHorse() { return horse; }
    public PartyRef getJockey() { return jockey; }
    public PartyRef getTrainer() { return trainer; }
    public Short getSaddleclothNo() { return saddleclothNo; }
    public String getStatus() { return status; }
}
