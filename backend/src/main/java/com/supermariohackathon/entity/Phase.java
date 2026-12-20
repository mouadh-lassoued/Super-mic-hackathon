package com.supermariohackathon.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "phases")
public class Phase {

    @Id
    @Column(length = 20)
    private String code;

    @Column(nullable = false, length = 100)
    private String label;

    @Column(name = "max_score")
    private Short maxScore;

    @Column(nullable = false)
    private boolean controllable;

    @Column(name = "sort_order", nullable = false)
    private short sortOrder;

    protected Phase() {
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public Short getMaxScore() {
        return maxScore;
    }

    public boolean isControllable() {
        return controllable;
    }

    public int getSortOrder() {
        return sortOrder;
    }
}
