package com.richcomes.garage.appointment.dto;

import com.richcomes.garage.appointment.enums.AppointmentStatus;

import java.time.LocalDate;
import java.time.LocalTime;

public record CustomerAppointmentResponse(
        Long id,
        String vehicleNumber,
        LocalDate requestedDate,
        LocalDate confirmedDate,
        LocalTime appointmentTime,
        AppointmentStatus status) {
}
