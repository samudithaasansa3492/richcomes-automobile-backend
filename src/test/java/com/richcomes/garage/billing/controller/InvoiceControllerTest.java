package com.richcomes.garage.billing.controller;

import com.richcomes.garage.billing.dto.InvoiceResponse;
import com.richcomes.garage.billing.enums.InvoiceStatus;
import com.richcomes.garage.billing.service.InvoiceService;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class InvoiceControllerTest {

    @Test
    void issuesInvoice() {
        InvoiceService invoiceService = mock(InvoiceService.class);
        InvoiceController controller =
                new InvoiceController(invoiceService);

        InvoiceResponse response = new InvoiceResponse();
        response.setStatus(InvoiceStatus.ISSUED);

        when(invoiceService.issueInvoice(1L))
                .thenReturn(response);

        ResponseEntity<InvoiceResponse> result =
                controller.issueInvoice(1L);

        assertEquals(200, result.getStatusCode().value());
        assertEquals(
                InvoiceStatus.ISSUED,
                result.getBody().getStatus()
        );

        verify(invoiceService).issueInvoice(1L);
    }

    @Test
    void cancelsInvoice() {
        InvoiceService invoiceService = mock(InvoiceService.class);
        InvoiceController controller =
                new InvoiceController(invoiceService);

        InvoiceResponse response = new InvoiceResponse();
        response.setStatus(InvoiceStatus.CANCELLED);

        when(invoiceService.cancelInvoice(1L))
                .thenReturn(response);

        ResponseEntity<InvoiceResponse> result =
                controller.cancelInvoice(1L);

        assertEquals(200, result.getStatusCode().value());
        assertEquals(
                InvoiceStatus.CANCELLED,
                result.getBody().getStatus()
        );

        verify(invoiceService).cancelInvoice(1L);
    }
}
