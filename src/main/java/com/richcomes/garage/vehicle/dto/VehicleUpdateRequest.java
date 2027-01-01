package com.richcomes.garage.vehicle.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.EnumSet;

@JsonIgnoreProperties({"vehicleNumber", "customerId"})
public class VehicleUpdateRequest {

    public enum Field {
        VEHICLE_TYPE, BRAND, MODEL, COLOUR, ENGINE_NUMBER, CHASSIS_NUMBER, TAG_NUMBER, DELIVERY_DATE, CURRENT_MILEAGE
    }

    private final EnumSet<Field> suppliedFields = EnumSet.noneOf(Field.class);

    public boolean has(Field field) {
        return suppliedFields.contains(field);
    }

    @Size(max = 50, message = "Vehicle type cannot exceed 50 characters")
    private String vehicleType;

    @Size(max = 60, message = "Brand cannot exceed 60 characters")
    private String brand;

    @Size(max = 80, message = "Model cannot exceed 80 characters")
    private String model;

    @Size(max = 40, message = "Colour cannot exceed 40 characters")
    private String colour;

    @Size(max = 80, message = "Engine number cannot exceed 80 characters")
    private String engineNumber;

    @Size(max = 80, message = "Chassis number cannot exceed 80 characters")
    private String chassisNumber;

    @Size(max = 50, message = "Tag number cannot exceed 50 characters")
    private String tagNumber;

    private LocalDate deliveryDate;

    @PositiveOrZero(message = "Current mileage cannot be negative")
    private Double currentMileage;

    public VehicleUpdateRequest() {
    }

    public String getVehicleType() {
        return vehicleType;
    }

    public void setVehicleType(String vehicleType) {
        suppliedFields.add(Field.VEHICLE_TYPE);
        this.vehicleType = vehicleType;
    }

    public String getBrand() {
        return brand;
    }

    public void setBrand(String brand) {
        suppliedFields.add(Field.BRAND);
        this.brand = brand;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        suppliedFields.add(Field.MODEL);
        this.model = model;
    }

    public String getColour() {
        return colour;
    }

    public void setColour(String colour) {
        suppliedFields.add(Field.COLOUR);
        this.colour = colour;
    }

    public String getEngineNumber() {
        return engineNumber;
    }

    public void setEngineNumber(String engineNumber) {
        suppliedFields.add(Field.ENGINE_NUMBER);
        this.engineNumber = engineNumber;
    }

    public String getChassisNumber() {
        return chassisNumber;
    }

    public void setChassisNumber(String chassisNumber) {
        suppliedFields.add(Field.CHASSIS_NUMBER);
        this.chassisNumber = chassisNumber;
    }

    public String getTagNumber() {
        return tagNumber;
    }

    public void setTagNumber(String tagNumber) {
        suppliedFields.add(Field.TAG_NUMBER);
        this.tagNumber = tagNumber;
    }

    public LocalDate getDeliveryDate() {
        return deliveryDate;
    }

    public void setDeliveryDate(LocalDate deliveryDate) {
        suppliedFields.add(Field.DELIVERY_DATE);
        this.deliveryDate = deliveryDate;
    }

    public Double getCurrentMileage() {
        return currentMileage;
    }

    public void setCurrentMileage(Double currentMileage) {
        suppliedFields.add(Field.CURRENT_MILEAGE);
        this.currentMileage = currentMileage;
    }
}
