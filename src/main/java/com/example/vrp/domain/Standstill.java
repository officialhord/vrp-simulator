package com.example.vrp.domain;

public interface Standstill {
    String getId();
    Location getLocation();
    Vehicle getVehicle();
    Long getDepartureTime();
}