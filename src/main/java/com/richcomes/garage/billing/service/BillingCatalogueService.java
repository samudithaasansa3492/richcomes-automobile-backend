package com.richcomes.garage.billing.service;

import com.richcomes.garage.billing.dto.BillingCatalogueResponses.CustomerOption;
import com.richcomes.garage.billing.dto.BillingCatalogueResponses.ItemOption;
import com.richcomes.garage.billing.dto.BillingCatalogueResponses.VehicleOption;
import com.richcomes.garage.billing.enums.InvoiceItemType;
import com.richcomes.garage.customer.entity.Customer;
import com.richcomes.garage.customer.enums.CustomerStatus;
import com.richcomes.garage.customer.repository.CustomerRepository;
import com.richcomes.garage.inventory.stockitem.entity.StockItem;
import com.richcomes.garage.inventory.stockitem.repository.StockItemRepository;
import com.richcomes.garage.service.entity.ServiceItem;
import com.richcomes.garage.service.repository.ServiceItemRepository;
import com.richcomes.garage.vehicle.entity.Vehicle;
import com.richcomes.garage.vehicle.enums.VehicleStatus;
import com.richcomes.garage.vehicle.repository.VehicleRepository;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class BillingCatalogueService {
    private final CustomerRepository customers;
    private final VehicleRepository vehicles;
    private final StockItemRepository stockItems;
    private final ServiceItemRepository serviceItems;

    public BillingCatalogueService(CustomerRepository customers, VehicleRepository vehicles,
            StockItemRepository stockItems, ServiceItemRepository serviceItems) {
        this.customers = customers;
        this.vehicles = vehicles;
        this.stockItems = stockItems;
        this.serviceItems = serviceItems;
    }

    public Customer customer(long id) {
        return customers.findById(id).filter(c -> c.getStatus() == CustomerStatus.ACTIVE)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Active customer not found"));
    }

    public Vehicle vehicle(long id, long customerId) {
        Vehicle vehicle = vehicles.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Vehicle not found"));
        if (vehicle.getStatus() != VehicleStatus.ACTIVE || vehicle.getCustomer() == null
                || !vehicle.getCustomer().getId().equals(customerId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Select an active vehicle belonging to the selected customer");
        }
        return vehicle;
    }

    public ItemOption item(InvoiceItemType type, Long id) {
        if (type == InvoiceItemType.PART) {
            StockItem item = stockItems.findById(id)
                    .filter(StockItem::isActive)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                            "Active inventory item not found"));
            return new ItemOption(item.getId(), type, item.getItemCode(), item.getItemName(), item.getSellingPrice());
        }
        if (type == InvoiceItemType.LABOUR) {
            ServiceItem item = serviceItems.findById(id)
                    .filter(x -> Boolean.TRUE.equals(x.getIsActive()))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                            "Active garage service not found"));
            if (item.getDefaultLabourRate() == null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Selected garage service does not have a labour rate");
            }
            return new ItemOption(item.getId(), type, "LABOUR-" + item.getId(), item.getName(),
                    item.getDefaultLabourRate());
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Only inventory parts and garage labour services can be selected from the catalogue");
    }

    public List<CustomerOption> customers() {
        return customers.findAll().stream()
                .filter(c -> c.getStatus() == CustomerStatus.ACTIVE)
                .map(c -> new CustomerOption(c.getId(), c.getName(), c.getCustomerType().name(),
                        c.getAddress(), c.getMobile(), c.getCity()))
                .toList();
    }

    public List<VehicleOption> vehicles(long customerId) {
        customer(customerId);
        return vehicles.findByCustomer_Id(customerId).stream()
                .filter(v -> v.getStatus() == VehicleStatus.ACTIVE)
                .map(v -> new VehicleOption(v.getId(), customerId, v.getVehicleNumber(), v.getModel(),
                        v.getEngineNumber(), v.getChassisNumber()))
                .toList();
    }

    public List<ItemOption> items(InvoiceItemType type) {
        if (type == InvoiceItemType.PART) {
            return stockItems.findByActiveTrue().stream()
                    .map(i -> new ItemOption(i.getId(), type, i.getItemCode(), i.getItemName(), i.getSellingPrice()))
                    .toList();
        }
        if (type == InvoiceItemType.LABOUR) {
            return serviceItems.findAll().stream()
                    .filter(i -> Boolean.TRUE.equals(i.getIsActive()) && i.getDefaultLabourRate() != null)
                    .map(i -> new ItemOption(i.getId(), type, "LABOUR-" + i.getId(), i.getName(),
                            i.getDefaultLabourRate()))
                    .toList();
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Item type must be PART or LABOUR");
    }
}
