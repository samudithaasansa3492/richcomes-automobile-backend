package com.richcomes.garage.inventory.stockmovement.service;

import com.richcomes.garage.inventory.store.entity.StoreLocation;
import com.richcomes.garage.inventory.store.entity.StoreStockBalance;
import com.richcomes.garage.inventory.store.repository.StoreLocationRepository;
import com.richcomes.garage.inventory.store.repository.StoreStockBalanceRepository;
import com.richcomes.garage.inventory.stockitem.entity.StockItem;
import com.richcomes.garage.inventory.stockitem.repository.StockItemRepository;
import com.richcomes.garage.inventory.stockmovement.dto.request.StockMovementRequest;
import com.richcomes.garage.inventory.stockmovement.dto.response.StockMovementResponse;
import com.richcomes.garage.inventory.stockmovement.entity.StockTransaction;
import com.richcomes.garage.inventory.stockmovement.enums.StockTransactionType;
import com.richcomes.garage.inventory.stockmovement.repository.StockTransactionRepository;

import com.richcomes.garage.inventory.supplier.repository.SupplierRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.HashSet;
import java.util.Set;

@Service
public class StockMovementService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    private final StockItemRepository itemRepository;
    private final StockTransactionRepository transactionRepository;
    private final StoreLocationRepository storeLocationRepository;
    private final StoreStockBalanceRepository storeStockBalanceRepository;

    private final SupplierRepository suppliers;

    public StockMovementService(
            SupplierRepository suppliers,
            StockItemRepository itemRepository,
            StockTransactionRepository transactionRepository,
            StoreLocationRepository storeLocationRepository,
            StoreStockBalanceRepository storeStockBalanceRepository) {

        this.suppliers = suppliers;
        this.itemRepository = itemRepository;
        this.transactionRepository = transactionRepository;
        this.storeLocationRepository = storeLocationRepository;
        this.storeStockBalanceRepository = storeStockBalanceRepository;
    }

    // RECORD A MOVEMENT AGAINST ONE SELECTED STORE.
    // The controller must continue to reject direct STOCK_IN and STOCK_OUT:
    // GRNs and Job Cards have their own trusted workflows.
    @Transactional
    public StockMovementResponse recordMovement(StockMovementRequest request) {

        if (request == null
                || request.getStockItemId() == null
                || request.getStockItemId() <= 0
                || request.getStoreLocationId() == null
                || request.getStoreLocationId() <= 0
                || request.getTransactionType() == null
                || !isValidQuantity(request.getQuantity())) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Valid stock item, store, transaction type and positive quantity are required"
            );
        }

        if (request.getReason() != null && request.getReason().length() > 500) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Reason cannot exceed 500 characters"
            );
        }

        StockTransactionType type = request.getTransactionType();
        BigDecimal quantity = request.getQuantity();

        // Enforce this rule inside the service as well as at the controller boundary.
        if (type == StockTransactionType.STOCK_IN
                || type == StockTransactionType.STOCK_OUT) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Direct STOCK_IN/STOCK_OUT is not permitted. Use GRN or Job Card workflows."
            );
        }

        if ((type == StockTransactionType.DAMAGE
                || type == StockTransactionType.WASTAGE
                || type == StockTransactionType.ADJUSTMENT_IN
                || type == StockTransactionType.ADJUSTMENT_OUT)
                && (request.getReason() == null || request.getReason().isBlank())) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Reason is required for this transaction"
            );
        }

        // Lock order: global item first, then store balance; same order as Job Card.
        StockItem item = itemRepository.findByIdForUpdate(request.getStockItemId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Stock item not found"));

        if (!item.isActive()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Cannot move stock for inactive item");
        }

        validateQuantityForUnit(item, quantity);

        BigDecimal globalBefore = item.getCurrentQuantity();
        validateExistingBalance(item, globalBefore, "global stock");

        Long storeId = request.getStoreLocationId();
        StoreLocation store = storeLocationRepository.findById(storeId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Store location not found"));

        if (!store.isActive()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Cannot adjust stock for an inactive store");
        }

        // Do not silently create a store balance: global stock may not yet be reconciled
        // across locations. A missing row requires explicit inventory setup/reconciliation.
        StoreStockBalance balance = storeStockBalanceRepository
                .findForUpdate(storeId, item.getId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Selected store balance is missing; inventory reconciliation required"));

        BigDecimal storeBefore = balance.getQuantity();
        validateExistingBalance(item, storeBefore, "selected store stock");

        validateStoreConsistency(item, balance);

        boolean increase = type == StockTransactionType.ADJUSTMENT_IN;
        BigDecimal globalAfter = increase
                ? globalBefore.add(quantity)
                : globalBefore.subtract(quantity);
        BigDecimal storeAfter = increase
                ? storeBefore.add(quantity)
                : storeBefore.subtract(quantity);

        if (globalAfter.compareTo(ZERO) < 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Insufficient global stock. Available: " + globalBefore.toPlainString());
        }

        if (storeAfter.compareTo(ZERO) < 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Insufficient stock in selected store. Available: "
                            + storeBefore.toPlainString());
        }

        if (!fitsQuantityColumn(globalAfter) || !fitsQuantityColumn(storeAfter)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Stock quantity exceeds supported range");
        }

        // Both updates and the transaction log commit/roll back together.
        balance.setQuantity(storeAfter);
        storeStockBalanceRepository.saveAndFlush(balance);

        item.setCurrentQuantity(globalAfter);
        itemRepository.saveAndFlush(item);

        StockTransaction transaction = new StockTransaction();
        transaction.setStockItem(item);
        transaction.setTransactionType(type);
        transaction.setQuantity(quantity);
        transaction.setQuantityBefore(globalBefore);
        transaction.setQuantityAfter(globalAfter);
        transaction.setReason(request.getReason());
        var authentication=org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (authentication!=null && authentication.getPrincipal() instanceof com.richcomes.garage.auth.security.AccountPrincipal actor) transaction.setPerformedBy(actor.accountId());

        // Dedicated FK is now authoritative for the store. Preserve the legacy
        // STORE_LOCATION reference to avoid breaking existing API consumers.
        transaction.setStoreLocation(store);
        transaction.setReferenceType("STORE_LOCATION");
        transaction.setReferenceId(storeId);

        if (request.getSupplierId() != null) {
            var supplier = suppliers.findById(request.getSupplierId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown supplier"));
            if (!supplier.isActive() || type != StockTransactionType.ADJUSTMENT_OUT) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid supplier return");
            }
            transaction.setReferenceType("PURCHASE_RETURN");
            transaction.setReferenceId(supplier.getId());
        }
        StockTransaction saved = transactionRepository.saveAndFlush(transaction);
        return mapToResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<StockMovementResponse> getAllTransactions() {
        return transactionRepository.findAllByOrderByCreatedAtDesc()
                .stream()
                .map(this::mapToResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<StockMovementResponse> getItemTransactions(Long itemId) {
        if (itemId == null || itemId <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Valid stock item ID is required");
        }
        if (!itemRepository.existsById(itemId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Stock item not found");
        }
        return transactionRepository.findByStockItemIdOrderByCreatedAtDesc(itemId)
                .stream()
                .map(this::mapToResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<StockMovementResponse> getStoreTransactions(Long storeId) {
        validateStoreExists(storeId);
        return transactionRepository.findByStoreLocationIdOrderByCreatedAtDesc(storeId)
                .stream()
                .map(this::mapToResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<StockMovementResponse> getItemStoreTransactions(Long itemId, Long storeId) {
        if (itemId == null || itemId <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Valid stock item ID is required");
        }
        if (!itemRepository.existsById(itemId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Stock item not found");
        }
        validateStoreExists(storeId);
        return transactionRepository
                .findByStockItemIdAndStoreLocationIdOrderByCreatedAtDesc(itemId, storeId)
                .stream()
                .map(this::mapToResponse)
                .toList();
    }

    private void validateStoreExists(Long storeId) {
        if (storeId == null || storeId <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Valid store location ID is required");
        }
        if (!storeLocationRepository.existsById(storeId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Store location not found");
        }
    }

    private void validateQuantityForUnit(StockItem item, BigDecimal quantity) {
        if (!isValidQuantity(quantity)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Invalid stock movement quantity");
        }
        String unit = item.getUnit();
        if ("PCS".equals(unit)) {
            if (quantity.stripTrailingZeros().scale() > 0) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "PCS items require whole-number quantities");
            }
        } else if (!"L".equals(unit) && !"ML".equals(unit)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Stock item has an invalid measurement unit");
        }
    }

    private void validateExistingBalance(
            StockItem item, BigDecimal quantity, String label) {
        if (quantity == null
                || quantity.compareTo(ZERO) < 0
                || !fitsQuantityColumn(quantity)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Invalid " + label + " quantity");
        }
        if ("PCS".equals(item.getUnit())
                && quantity.stripTrailingZeros().scale() > 0) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "PCS item has fractional " + label + " balance");
        }
    }

    // The parent stock item write lock serializes all compliant stock writers.
    private void validateStoreConsistency(StockItem item, StoreStockBalance selected) {
        BigDecimal total = ZERO;
        Set<Long> stores = new HashSet<>();
        boolean selectedFound = false;
        Long selectedId = selected.getStoreLocation().getId();
        for (StoreStockBalance row : storeStockBalanceRepository.findByStockItemId(item.getId())) {
            if (row == null || row.getStoreLocation() == null
                    || row.getStoreLocation().getId() == null
                    || row.getStockItem() == null
                    || !item.getId().equals(row.getStockItem().getId())
                    || !stores.add(row.getStoreLocation().getId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Invalid store balance; inventory reconciliation required");
            }
            validateExistingBalance(item, row.getQuantity(), "store stock");
            if (selectedId.equals(row.getStoreLocation().getId())) {
                selectedFound = row.getQuantity().compareTo(selected.getQuantity()) == 0;
            }
            total = total.add(row.getQuantity());
        }
        if (!selectedFound || total.compareTo(item.getCurrentQuantity()) != 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Global and store stock balances disagree; inventory reconciliation required");
        }
    }

    private boolean isValidQuantity(BigDecimal quantity) {
        return quantity != null
                && quantity.compareTo(ZERO) > 0
                && fitsQuantityColumn(quantity);
    }

    private boolean fitsQuantityColumn(BigDecimal quantity) {
        if (quantity == null) {
            return false;
        }
        BigDecimal normalized = quantity.stripTrailingZeros();
        int fractionDigits = Math.max(0, normalized.scale());
        int integerDigits = Math.max(0,
                normalized.precision() - normalized.scale());
        return fractionDigits <= 3 && integerDigits <= 11;
    }

    private StockMovementResponse mapToResponse(StockTransaction transaction) {
        StockMovementResponse response = new StockMovementResponse();
        StockItem item = transaction.getStockItem();

        response.setId(transaction.getId());
        response.setStockItemId(item.getId());
        if (transaction.getStoreLocation() != null) {
            StoreLocation store = transaction.getStoreLocation();
            response.setStoreLocationId(store.getId());
            response.setStoreCode(store.getStoreCode());
            response.setStoreName(store.getStoreName());
        }
        response.setItemCode(item.getItemCode());
        response.setItemName(item.getItemName());
        response.setTransactionType(transaction.getTransactionType());
        response.setQuantity(transaction.getQuantity());
        response.setQuantityBefore(transaction.getQuantityBefore());
        response.setQuantityAfter(transaction.getQuantityAfter());
        response.setReferenceType(transaction.getReferenceType());
        response.setReferenceId(transaction.getReferenceId());
        response.setReason(transaction.getReason());
        response.setPerformedBy(transaction.getPerformedBy());
        response.setCreatedAt(transaction.getCreatedAt());
        return response;
    }
}
