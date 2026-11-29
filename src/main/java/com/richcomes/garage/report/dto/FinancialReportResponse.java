package com.richcomes.garage.report.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Member 06 - Financial Reports.
 *
 * F3 - Billing, Payments and Cash Ledger Integration.
 *
 * Separates recorded service values, invoice amounts,
 * actual payments and cash flow.
 */
public class FinancialReportResponse {

    private ReportMetadata metadata;

    // =====================================================
    // SERVICE HISTORY REVENUE
    // =====================================================

    private BigDecimal recordedServiceRevenue;
    private long recordedServiceCount;
    private BigDecimal averageServiceTicketValue;

    // =====================================================
    // JOB BILLABLE BREAKDOWN
    // =====================================================

    private BigDecimal jobLabourRevenue;
    private BigDecimal jobPartsRevenue;
    private BigDecimal jobBillableTotal;

    // =====================================================
    // F3 - INVOICE AND PAYMENT INTEGRATION
    // =====================================================

    private BigDecimal totalInvoicedAmount;
    private BigDecimal totalPaymentsReceived;
    private BigDecimal totalOutstandingAmount;

    // =====================================================
    // F3 - CASH LEDGER INTEGRATION
    // =====================================================

    private BigDecimal cashInflow;
    private BigDecimal cashOutflow;
    private BigDecimal netCashFlow;

    // =====================================================
    // PROCUREMENT AND COSTS
    // =====================================================

    private BigDecimal confirmedGrnProcurementSpend;
    private BigDecimal draftGrnPendingValue;
    private BigDecimal netOperatingCashEstimate;

    // =====================================================
    // CUSTOMER AND PAYROLL BASELINES
    // =====================================================

    private BigDecimal totalCustomerCreditLimitPool;
    private long activeEmployeeCount;
    private BigDecimal activeStaffDailyRateTotal;

    // =====================================================
    // BILLING INTEGRATION INFORMATION
    // =====================================================

    private String billingIntegrationNote;

    // =====================================================
    // FINANCIAL CHARTS
    // =====================================================

    private List<ChartSeriesDTO.TimeSeriesPoint>
            financialTrend;

    private List<ChartSeriesDTO.ChartSegment>
            revenueComposition;

    private List<ChartSeriesDTO.ChartSegment>
            paymentMethodBreakdown;

    // =====================================================
    // CONSTRUCTOR
    // =====================================================

    public FinancialReportResponse() {
    }

    // =====================================================
    // METADATA
    // =====================================================

    public ReportMetadata getMetadata() {
        return metadata;
    }

    public void setMetadata(ReportMetadata metadata) {
        this.metadata = metadata;
    }

    // =====================================================
    // SERVICE HISTORY REVENUE
    // =====================================================

    public BigDecimal getRecordedServiceRevenue() {
        return recordedServiceRevenue;
    }

    public void setRecordedServiceRevenue(
            BigDecimal recordedServiceRevenue) {

        this.recordedServiceRevenue =
                recordedServiceRevenue;
    }

    public long getRecordedServiceCount() {
        return recordedServiceCount;
    }

    public void setRecordedServiceCount(
            long recordedServiceCount) {

        this.recordedServiceCount =
                recordedServiceCount;
    }

    public BigDecimal getAverageServiceTicketValue() {
        return averageServiceTicketValue;
    }

    public void setAverageServiceTicketValue(
            BigDecimal averageServiceTicketValue) {

        this.averageServiceTicketValue =
                averageServiceTicketValue;
    }

    // =====================================================
    // JOB BILLABLE BREAKDOWN
    // =====================================================

    public BigDecimal getJobLabourRevenue() {
        return jobLabourRevenue;
    }

    public void setJobLabourRevenue(
            BigDecimal jobLabourRevenue) {

        this.jobLabourRevenue = jobLabourRevenue;
    }

    public BigDecimal getJobPartsRevenue() {
        return jobPartsRevenue;
    }

    public void setJobPartsRevenue(
            BigDecimal jobPartsRevenue) {

        this.jobPartsRevenue = jobPartsRevenue;
    }

    public BigDecimal getJobBillableTotal() {
        return jobBillableTotal;
    }

    public void setJobBillableTotal(
            BigDecimal jobBillableTotal) {

        this.jobBillableTotal = jobBillableTotal;
    }

    // =====================================================
    // F3 - INVOICES AND PAYMENTS
    // =====================================================

    public BigDecimal getTotalInvoicedAmount() {
        return totalInvoicedAmount;
    }

    public void setTotalInvoicedAmount(
            BigDecimal totalInvoicedAmount) {

        this.totalInvoicedAmount =
                totalInvoicedAmount;
    }

    public BigDecimal getTotalPaymentsReceived() {
        return totalPaymentsReceived;
    }

    public void setTotalPaymentsReceived(
            BigDecimal totalPaymentsReceived) {

        this.totalPaymentsReceived =
                totalPaymentsReceived;
    }

    public BigDecimal getTotalOutstandingAmount() {
        return totalOutstandingAmount;
    }

    public void setTotalOutstandingAmount(
            BigDecimal totalOutstandingAmount) {

        this.totalOutstandingAmount =
                totalOutstandingAmount;
    }

    // =====================================================
    // F3 - CASH LEDGER
    // =====================================================

    public BigDecimal getCashInflow() {
        return cashInflow;
    }

    public void setCashInflow(BigDecimal cashInflow) {
        this.cashInflow = cashInflow;
    }

    public BigDecimal getCashOutflow() {
        return cashOutflow;
    }

    public void setCashOutflow(BigDecimal cashOutflow) {
        this.cashOutflow = cashOutflow;
    }

    public BigDecimal getNetCashFlow() {
        return netCashFlow;
    }

    public void setNetCashFlow(BigDecimal netCashFlow) {
        this.netCashFlow = netCashFlow;
    }

    // =====================================================
    // PROCUREMENT AND COSTS
    // =====================================================

    public BigDecimal getConfirmedGrnProcurementSpend() {
        return confirmedGrnProcurementSpend;
    }

    public void setConfirmedGrnProcurementSpend(
            BigDecimal confirmedGrnProcurementSpend) {

        this.confirmedGrnProcurementSpend =
                confirmedGrnProcurementSpend;
    }

    public BigDecimal getDraftGrnPendingValue() {
        return draftGrnPendingValue;
    }

    public void setDraftGrnPendingValue(
            BigDecimal draftGrnPendingValue) {

        this.draftGrnPendingValue =
                draftGrnPendingValue;
    }

    public BigDecimal getNetOperatingCashEstimate() {
        return netOperatingCashEstimate;
    }

    public void setNetOperatingCashEstimate(
            BigDecimal netOperatingCashEstimate) {

        this.netOperatingCashEstimate =
                netOperatingCashEstimate;
    }

    // =====================================================
    // CUSTOMER AND PAYROLL BASELINES
    // =====================================================

    public BigDecimal getTotalCustomerCreditLimitPool() {
        return totalCustomerCreditLimitPool;
    }

    public void setTotalCustomerCreditLimitPool(
            BigDecimal totalCustomerCreditLimitPool) {

        this.totalCustomerCreditLimitPool =
                totalCustomerCreditLimitPool;
    }

    public long getActiveEmployeeCount() {
        return activeEmployeeCount;
    }

    public void setActiveEmployeeCount(
            long activeEmployeeCount) {

        this.activeEmployeeCount = activeEmployeeCount;
    }

    public BigDecimal getActiveStaffDailyRateTotal() {
        return activeStaffDailyRateTotal;
    }

    public void setActiveStaffDailyRateTotal(
            BigDecimal activeStaffDailyRateTotal) {

        this.activeStaffDailyRateTotal =
                activeStaffDailyRateTotal;
    }

    // =====================================================
    // BILLING INTEGRATION NOTE
    // =====================================================

    public String getBillingIntegrationNote() {
        return billingIntegrationNote;
    }

    public void setBillingIntegrationNote(
            String billingIntegrationNote) {

        this.billingIntegrationNote =
                billingIntegrationNote;
    }

    // =====================================================
    // FINANCIAL TREND
    // =====================================================

    public List<ChartSeriesDTO.TimeSeriesPoint>
    getFinancialTrend() {

        return financialTrend;
    }

    public void setFinancialTrend(
            List<ChartSeriesDTO.TimeSeriesPoint>
                    financialTrend) {

        this.financialTrend = financialTrend;
    }

    // =====================================================
    // REVENUE COMPOSITION
    // =====================================================

    public List<ChartSeriesDTO.ChartSegment>
    getRevenueComposition() {

        return revenueComposition;
    }

    public void setRevenueComposition(
            List<ChartSeriesDTO.ChartSegment>
                    revenueComposition) {

        this.revenueComposition =
                revenueComposition;
    }

    // =====================================================
    // F3 - PAYMENT METHOD BREAKDOWN
    // =====================================================

    public List<ChartSeriesDTO.ChartSegment>
    getPaymentMethodBreakdown() {

        return paymentMethodBreakdown;
    }

    public void setPaymentMethodBreakdown(
            List<ChartSeriesDTO.ChartSegment>
                    paymentMethodBreakdown) {

        this.paymentMethodBreakdown =
                paymentMethodBreakdown;
    }
}
