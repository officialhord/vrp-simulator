package com.example.vrp.domain;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class Customer implements Standstill {
    private String id;
    private Location location;
    private int demand;
    private long readyTime;
    private long dueTime;
    private long serviceDuration;

    // OptaPlanner Shadow Variables
    private Vehicle vehicle;
    private Long arrivalTime;
    private Long departureTime;
    private Integer vehicleIndex;

    public Customer(String id, Location location, int demand, long readyTime, long dueTime, long serviceDuration) {
        this.id = id;
        this.location = location;
        this.demand = demand;
        this.readyTime = readyTime;
        this.dueTime = dueTime;
        this.serviceDuration = serviceDuration;
    }
}