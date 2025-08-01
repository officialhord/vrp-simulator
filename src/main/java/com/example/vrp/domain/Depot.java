package com.example.vrp.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class Depot implements Standstill {
    private String id;
    private Location location;

    @Override
    public Vehicle getVehicle() {
        return null;
    }

    @Override
    public Long getDepartureTime() {
        return 0L;
    }
}