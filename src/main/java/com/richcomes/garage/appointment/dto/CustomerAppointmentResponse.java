package com.richcomes.garage.appointment.dto;

import com.richcomes.garage.appointment.enums.AppointmentStatus;

import java.time.LocalDate;
import java.time.LocalTime;

public record CustomerAppointmentResponse(
        Long appointmentId,
        String vehicleNumber,
        LocalDate requestedDate,
        LocalDate confirmedDate,
        LocalTime appointmentTime,
        String serviceDescription,
        AppointmentStatus status) {
}
