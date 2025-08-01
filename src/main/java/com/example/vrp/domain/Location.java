package com.example.vrp.domain;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class Location {
    private String id;
    private double latitude;
    private double longitude;

    public String getLatLngString() {
        return latitude + "," + longitude;
    }
}