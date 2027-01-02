
package com.richcomes.garage.customer.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.Locale;

public class CustomerUpdateRequest {

    @Size(max = 150, message = "Name cannot exceed 150 characters")
    private String name;
    private boolean nameProvided;

    @Size(max = 255, message = "Address cannot exceed 255 characters")
    private String address;
    private boolean addressProvided;

    @Pattern(
            regexp = "^(?:$|\\d{9}[VvXx]|\\d{12})$",
            message = "Invalid Sri Lankan NIC format"
    )
    private String nic;
    private boolean nicProvided;

    @Size(
            min = 10,
            max = 10,
            message = "Mobile number must contain exactly 10 digits"
    )
    @Pattern(
            regexp = "^07[0-9]{8}$",
            message = "Enter a valid Sri Lankan mobile number (07XXXXXXXX)"
    )
    private String mobile;
    private boolean mobileProvided;

    @Size(
            max = 10,
            message = "Office number cannot exceed 10 characters"
    )
    @Pattern(
            regexp = "^(?:$|07[0-9]{8}|0(?:11|21|23|24|25|26|27|31|32|33|34|35|36|37|38|41|45|47|51|52|54|55|57|63|65|66|67|81|91)[0-9]{7})$",
            message = "Enter a valid 10-digit Sri Lankan mobile or landline number"
    )
    private String officeNumber;
    private boolean officeNumberProvided;

    @Email(message = "Invalid email format")
    @Size(max = 120, message = "Email cannot exceed 120 characters")
    private String email;
    private boolean emailProvided;

    @Size(max = 50, message = "VAT number cannot exceed 50 characters")
    private String vatNumber;
    private boolean vatNumberProvided;

    @PositiveOrZero(message = "Credit limit cannot be negative")
    @Digits(
            integer = 10,
            fraction = 2,
            message = "Credit limit must have at most 10 integer digits and 2 decimal places"
    )
    private BigDecimal creditLimit;
    private boolean creditLimitProvided;

    public CustomerUpdateRequest() {
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        nameProvided = true;
        this.name = name;
    }

    public boolean nameProvided() {
        return nameProvided;
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        addressProvided = true;
        this.address = address;
    }

    public boolean addressProvided() {
        return addressProvided;
    }

    public String getNic() {
        return nic;
    }

    public void setNic(String nic) {
        nicProvided = true;
        nic = nic == null ? null : nic.trim();
        this.nic = nic == null || nic.isBlank()
                ? null
                : nic.toUpperCase(Locale.ROOT);
    }

    public boolean nicProvided() {
        return nicProvided;
    }

    public String getMobile() {
        return mobile;
    }

    public void setMobile(String mobile) {
        mobileProvided = true;
        this.mobile = mobile == null ? null : mobile.trim();
    }

    public boolean mobileProvided() {
        return mobileProvided;
    }

    public String getOfficeNumber() {
        return officeNumber;
    }

    public void setOfficeNumber(String officeNumber) {
        officeNumberProvided = true;
        this.officeNumber = officeNumber == null
                ? null
                : officeNumber.trim();
    }

    public boolean officeNumberProvided() {
        return officeNumberProvided;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        emailProvided = true;
        String normalized = email == null
                ? null
                : email.trim();
        this.email = normalized == null || normalized.isBlank()
                ? null
                : normalized.toLowerCase(Locale.ROOT);
    }

    public boolean emailProvided() {
        return emailProvided;
    }

    public String getVatNumber() {
        return vatNumber;
    }

    public void setVatNumber(String vatNumber) {
        vatNumberProvided = true;
        this.vatNumber = vatNumber == null
                ? null
                : vatNumber.trim();
    }

    public boolean vatNumberProvided() {
        return vatNumberProvided;
    }

    public BigDecimal getCreditLimit() {
        return creditLimit;
    }

    public void setCreditLimit(BigDecimal creditLimit) {
        creditLimitProvided = true;
        this.creditLimit = creditLimit;
    }

    public boolean creditLimitProvided() {
        return creditLimitProvided;
    }
}
