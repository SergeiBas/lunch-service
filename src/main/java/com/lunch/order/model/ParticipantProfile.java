package com.lunch.order.model;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

public class ParticipantProfile implements Serializable {

    private final String name;
    private final ArrayList<Long> allergenIds;

    public ParticipantProfile(String name, List<Long> allergenIds) {
        this.name = name;
        this.allergenIds = allergenIds == null ? new ArrayList<>() : new ArrayList<>(allergenIds);
    }

    public String getName() { return name; }
    public List<Long> getAllergenIds() { return allergenIds; }
}