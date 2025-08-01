package com.example.vrp.domain;

import ai.timefold.solver.core.api.domain.entity.PlanningEntity;
import ai.timefold.solver.core.api.domain.variable.PlanningListVariable;
import ai.timefold.solver.core.api.domain.variable.PlanningVariable;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@PlanningEntity


@Data
@NoArgsConstructor
public class Vehicle {

    private String id;
    private int capacity;
    private Depot depot;

    @PlanningListVariable(valueRangeProviderRefs = {"customerRange"},
            allowsUnassignedValues = true)
    private List<Customer> customers = new ArrayList<>();

    public Vehicle(String id, int capacity, Depot depot) {
        this.id = id;
        this.capacity = capacity;
        this.depot = depot;
    }
}