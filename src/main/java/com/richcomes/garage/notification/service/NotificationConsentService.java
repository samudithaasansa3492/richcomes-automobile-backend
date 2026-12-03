package com.richcomes.garage.notification.service;

import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerStatus;
import com.richcomes.garage.customer.service.CustomerService;
import com.richcomes.garage.notification.enums.NotificationChannel;

import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class NotificationConsentService {

    private final CustomerService customers;

    public NotificationConsentService(
            CustomerService customers) {

        this.customers = customers;
    }

    public boolean isAllowed(
            Long id,
            NotificationChannel channel,
            String recipient) {

        if (channel == NotificationChannel.SYSTEM) {
            return true;
        }

        if (channel == null
                || id == null
                || id <= 0
                || recipient == null
                || recipient.isBlank()) {

            return false;
        }

        Customer c;

        try {

            c = customers.getCustomerEntityById(id);

        } catch (ResponseStatusException e) {

            if (e.getStatusCode().value() == 404) {
                return false;
            }

            throw e;
        }

        if (c == null
                || c.getStatus() != CustomerStatus.ACTIVE) {

            return false;
        }

        return switch (channel) {

            case SMS ->

                    c.isSmsConsent()
                    && c.isMobileVerified()
                    && c.getMobile() != null
                    && recipient.trim().matches(
                            "^(?:\\+94|0)7[0-9]{8}$"
                    )
                    && normalize(c.getMobile())
                            .equals(normalize(recipient));

            case EMAIL ->

                    c.isEmailConsent()
                    && c.isEmailVerified()
                    && c.getEmail() != null
                    && c.getEmail().trim()
                            .equalsIgnoreCase(recipient.trim());

            case SYSTEM -> true;
        };
    }

    private String normalize(String phone) {

        String p = phone.trim();

        return p.startsWith("07")
                ? "+94" + p.substring(1)
                : p;
    }
}
