package com.example.vrp.domain;

import ai.timefold.solver.core.api.domain.solution.PlanningEntityCollectionProperty;
import ai.timefold.solver.core.api.domain.solution.PlanningSolution;
import ai.timefold.solver.core.api.domain.solution.ProblemFactCollectionProperty;
import ai.timefold.solver.core.api.domain.solution.ProblemFactProperty;
import ai.timefold.solver.core.api.domain.valuerange.ValueRangeProvider;
import ai.timefold.solver.core.api.score.buildin.hardsoftlong.HardSoftLongScore;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@PlanningSolution
@Data
@NoArgsConstructor
public class VehicleRoutingSolution {

    @ProblemFactCollectionProperty
    private List<Depot> depotList;

    @ProblemFactCollectionProperty
    @ValueRangeProvider(id = "customerRange")
    private List<Customer> customerList;

    @PlanningEntityCollectionProperty
    private List<Vehicle> vehicleList;

    @ProblemFactProperty
    private Map<String, Map<String, Long>> travelTimeMatrix;

    private HardSoftLongScore score;

    public VehicleRoutingSolution(List<Depot> depotList, List<Customer> customerList, List<Vehicle> vehicleList, Map<String, Map<String, Long>> travelTimeMatrix) {
        this.depotList = depotList;
        this.customerList = customerList;
        this.vehicleList = vehicleList;
        this.travelTimeMatrix = travelTimeMatrix;
    }
}