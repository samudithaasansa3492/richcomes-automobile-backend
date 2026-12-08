package com.richcomes.garage.service.service;
import com.richcomes.garage.inventory.store.entity.StoreLocation;
import com.richcomes.garage.inventory.store.entity.StoreStockBalance;
import com.richcomes.garage.inventory.store.repository.StoreLocationRepository;
import com.richcomes.garage.inventory.store.repository.StoreStockBalanceRepository;
import com.richcomes.garage.inventory.stockitem.entity.StockItem;
import com.richcomes.garage.inventory.stockitem.repository.StockItemRepository;
import com.richcomes.garage.inventory.stockmovement.entity.StockTransaction;
import com.richcomes.garage.inventory.stockmovement.enums.StockTransactionType;
import com.richcomes.garage.inventory.stockmovement.repository.StockTransactionRepository;
import com.richcomes.garage.service.dto.ServiceJobPartDTO;
import com.richcomes.garage.service.entity.ServiceJob;
import com.richcomes.garage.service.entity.ServiceJobPart;
import com.richcomes.garage.service.repository.ServiceJobPartRepository;
import com.richcomes.garage.service.repository.ServiceJobRepository;
import com.richcomes.garage.service.service.impl.ServiceJobPartServiceImpl;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ServiceJobPartServiceImplTest {

    @Mock private ServiceJobPartRepository repository;
    @Mock private ServiceJobRepository jobRepository;
    @Mock private StockItemRepository stockItemRepository;
    @Mock private StockTransactionRepository transactionRepository;
    @Mock private StoreLocationRepository storeLocationRepository;
    @Mock private StoreStockBalanceRepository storeStockBalanceRepository;
    @Mock private EntityManager entityManager;
    @InjectMocks private ServiceJobPartServiceImpl service;

    private StockItem stockItem;
    private ServiceJob job;
    private StoreLocation store;
    private StoreStockBalance balance;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "entityManager", entityManager);
        stockItem = new StockItem();
        stockItem.setId(1L);
        stockItem.setItemCode("OIL-001");
        stockItem.setItemName("Engine Oil");
        stockItem.setCurrentQuantity(new BigDecimal("10.000"));
        stockItem.setActive(true);
        stockItem.setUnit("L");
        stockItem.setSellingPrice(new BigDecimal("1250.50"));

        job = new ServiceJob();
        job.setId(100L);
        job.setStatus(ServiceJob.JobStatus.IN_PROGRESS);

        store = new StoreLocation();
        ReflectionTestUtils.setField(store, "id", 2L);
        store.setActive(true);

        balance = new StoreStockBalance();
        balance.setStoreLocation(store);
        balance.setStockItem(stockItem);
        balance.setQuantity(new BigDecimal("6.000"));
    }

    private ServiceJobPartDTO createRequest(double quantity) {
        ServiceJobPartDTO dto = new ServiceJobPartDTO();
        dto.setServiceJobId(100L);
        dto.setPartId(1L);
        dto.setStoreLocationId(2L);
        dto.setQuantity(quantity);
        return dto;
    }

    private void mockJobLookup() {
        when(jobRepository.findLockedById(100L))
                .thenReturn(Optional.of(job));
    }
    private void mockStockLookup() {
        when(stockItemRepository.findByIdForUpdate(1L))
                .thenReturn(Optional.of(stockItem));
    }
    private void mockStoreLookup() {
        when(storeLocationRepository.findById(2L)).thenReturn(Optional.of(store));
    }

    private void mockAddPart() {

        mockJobLookup();
        mockStockLookup();
        mockStoreLookup();

        when(storeStockBalanceRepository.findForUpdate(2L, 1L))
                .thenReturn(Optional.of(balance));

        when(repository.saveAndFlush(any(ServiceJobPart.class)))
                .thenAnswer(invocation -> {
                    ServiceJobPart part = invocation.getArgument(0);
                    part.setId(50L);
                    return part;
                });
    }

    private ServiceJobPart jobPart(double quantity) {
        ServiceJobPart part = new ServiceJobPart();
        part.setId(50L);
        part.setServiceJob(job);
        part.setPartId(1L);
        part.setStoreLocation(store);
        part.setQuantity(quantity);
        return part;
    }


    private void mockRemoval(ServiceJobPart part) {

        when(repository.findServiceJobIdByPartId(50L))
                .thenReturn(Optional.of(100L));

        when(jobRepository.findLockedById(100L))
                .thenReturn(Optional.of(job));

        when(entityManager.find(
                ServiceJobPart.class,
                50L,
                LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(part);

        mockOriginalIssue(part);
        mockStockLookup();

        when(storeStockBalanceRepository.findForUpdate(2L, 1L))
                .thenReturn(Optional.of(balance));
    }


    private void mockOriginalIssue(ServiceJobPart part) {
        StockTransaction issue = validIssue();
        BigDecimal quantity = BigDecimal.valueOf(part.getQuantity());
        issue.setQuantity(quantity);
        issue.setQuantityAfter(stockItem.getCurrentQuantity());
        issue.setQuantityBefore(stockItem.getCurrentQuantity().add(quantity));
        when(transactionRepository.findByReferenceTypeAndReferenceId("JOB_PART", part.getId()))
                .thenReturn(List.of(issue));
    }

    private StoreStockBalance otherBalance(String quantity) {
        StoreLocation other = new StoreLocation();
        ReflectionTestUtils.setField(other, "id", 3L);
        StoreStockBalance row = new StoreStockBalance();
        row.setStoreLocation(other);
        row.setStockItem(stockItem);
        row.setQuantity(new BigDecimal(quantity));
        return row;
    }

    private void mockConsistentBalances() {
        when(storeStockBalanceRepository.findByStockItemId(1L))
                .thenReturn(List.of(balance, otherBalance("4.000")));
    }

    private void assertQuantity(String expected, BigDecimal actual) {
        assertNotNull(actual);
        assertEquals(0, new BigDecimal(expected).compareTo(actual));
    }

    private void assertStatus(int expected, ExecutableAction action) {
        ResponseStatusException exception = assertThrows(ResponseStatusException.class, action::run);
        assertEquals(expected, exception.getStatusCode().value());
    }

    @FunctionalInterface
    private interface ExecutableAction { void run(); }

    @Test
    void addPart_ShouldDeductStock() {
        mockAddPart();
        mockConsistentBalances();
        ServiceJobPartDTO result = service.addJobPart(createRequest(2.0));
        assertEquals(50L, result.getId());
        assertEquals(2L, result.getStoreLocationId());
        assertQuantity("8.000", stockItem.getCurrentQuantity());
        assertQuantity("4.000", balance.getQuantity());
        verify(stockItemRepository).saveAndFlush(stockItem);
        verify(storeStockBalanceRepository).saveAndFlush(balance);
        ArgumentCaptor<StockTransaction> captor = ArgumentCaptor.forClass(StockTransaction.class);
        verify(transactionRepository).save(captor.capture());
        StockTransaction transaction = captor.getValue();
        assertEquals(StockTransactionType.STOCK_OUT, transaction.getTransactionType());
        assertQuantity("2.000", transaction.getQuantity());
        assertQuantity("10.000", transaction.getQuantityBefore());
        assertQuantity("8.000", transaction.getQuantityAfter());
        assertEquals("JOB_PART", transaction.getReferenceType());
        assertEquals(50L, transaction.getReferenceId());
    }

    @Test
    void addDecimalPart_ShouldDeductPrecisely() {
        mockAddPart();
        mockConsistentBalances();
        service.addJobPart(createRequest(1.5));
        assertQuantity("8.500", stockItem.getCurrentQuantity());
        assertQuantity("4.500", balance.getQuantity());
        ArgumentCaptor<StockTransaction> captor = ArgumentCaptor.forClass(StockTransaction.class);
        verify(transactionRepository).save(captor.capture());
        assertQuantity("1.500", captor.getValue().getQuantity());
        assertQuantity("8.500", captor.getValue().getQuantityAfter());
    }

    @Test
    void insufficientStock_ShouldReject() {

        mockJobLookup();
        mockStockLookup();

        assertStatus(400,
                () -> service.addJobPart(createRequest(15.0)));

        assertQuantity("10.000", stockItem.getCurrentQuantity());

        verify(repository, never())
                .saveAndFlush(any(ServiceJobPart.class));

        verifyNoInteractions(
                transactionRepository,
                storeStockBalanceRepository);
    }

    @Test
    void inactiveStockItem_ShouldReject() {

        stockItem.setActive(false);

        mockJobLookup();
        mockStockLookup();

        assertStatus(400,
                () -> service.addJobPart(createRequest(1.0)));

        verifyNoInteractions(
                repository,
                transactionRepository,
                storeLocationRepository);
    }

    @Test
    void zeroQuantity_ShouldReject() {

        mockJobLookup();

        assertStatus(400,
                () -> service.addJobPart(createRequest(0.0)));

        verifyNoInteractions(
                stockItemRepository,
                transactionRepository,
                repository);
    }

    @Test
    void negativeQuantity_ShouldReject() {

        mockJobLookup();

        assertStatus(400,
                () -> service.addJobPart(createRequest(-1.0)));

        verifyNoInteractions(
                stockItemRepository,
                transactionRepository,
                repository);
    }

    @Test
    void invalidDecimalPrecision_ShouldReject() {

        mockJobLookup();

        assertStatus(400,
                () -> service.addJobPart(createRequest(1.2345)));

        verifyNoInteractions(
                stockItemRepository,
                transactionRepository,
                repository);
    }

    @Test
    void removePart_ShouldRestoreStock() {
        stockItem.setCurrentQuantity(new BigDecimal("8.500"));
        balance.setQuantity(new BigDecimal("4.500"));
        ServiceJobPart part = jobPart(1.5);
        mockRemoval(part);
        mockConsistentBalances();
        service.removeJobPart(50L);
        assertQuantity("10.000", stockItem.getCurrentQuantity());
        assertQuantity("6.000", balance.getQuantity());
        verify(repository).delete(part);
        verify(storeStockBalanceRepository).saveAndFlush(balance);
        ArgumentCaptor<StockTransaction> captor = ArgumentCaptor.forClass(StockTransaction.class);
        verify(transactionRepository).save(captor.capture());
        StockTransaction transaction = captor.getValue();
        assertEquals(StockTransactionType.STOCK_IN, transaction.getTransactionType());
        assertQuantity("1.500", transaction.getQuantity());
        assertQuantity("8.500", transaction.getQuantityBefore());
        assertQuantity("10.000", transaction.getQuantityAfter());
        assertEquals("JOB_PART", transaction.getReferenceType());
        assertEquals(50L, transaction.getReferenceId());
    }

    @Test
    void removeNonExistingPart_ShouldReject() {
        when(repository.findServiceJobIdByPartId(99L))
                .thenReturn(Optional.empty());
        assertStatus(404, () -> service.removeJobPart(99L));
        verifyNoInteractions(stockItemRepository, transactionRepository);
    }

    @Test
    void getPartsByJobId_ShouldReturnParts() {
        ServiceJobPart part = jobPart(2.0);
        when(repository.findByServiceJobId(100L)).thenReturn(List.of(part));
        List<ServiceJobPartDTO> result = service.getPartsByJobId(100L);
        assertEquals(1, result.size());
        assertEquals(50L, result.get(0).getId());
        assertEquals(1L, result.get(0).getPartId());
        assertEquals(2L, result.get(0).getStoreLocationId());
    }

    @Test
    void missingStoreId_ShouldRejectBeforeStockLookup() {
        ServiceJobPartDTO dto = createRequest(1.0);
        dto.setStoreLocationId(null);
        assertStatus(400, () -> service.addJobPart(dto));
        verifyNoInteractions(stockItemRepository, storeLocationRepository, transactionRepository);
    }

    @Test
    void unknownStore_ShouldReject() {
        mockJobLookup();
        mockStockLookup();
        when(storeLocationRepository.findById(2L)).thenReturn(Optional.empty());
        assertStatus(404, () -> service.addJobPart(createRequest(1.0)));
        verifyNoInteractions(storeStockBalanceRepository, transactionRepository);
    }

    @Test
    void inactiveStore_ShouldReject() {
        store.setActive(false);
        mockJobLookup();
        mockStockLookup();
        mockStoreLookup();
        assertStatus(400, () -> service.addJobPart(createRequest(1.0)));
        verifyNoInteractions(storeStockBalanceRepository, transactionRepository);
    }

    @Test
    void missingStoreBalance_ShouldReject() {
        mockJobLookup();
        mockStockLookup();
        mockStoreLookup();
        when(storeStockBalanceRepository.findForUpdate(2L, 1L)).thenReturn(Optional.empty());
        assertStatus(400, () -> service.addJobPart(createRequest(1.0)));
        verifyNoInteractions(transactionRepository);
        verify(repository, never()).saveAndFlush(any(ServiceJobPart.class));
    }

    @Test
    void insufficientSelectedStoreStock_ShouldRejectWithoutChangingGlobal() {
        balance.setQuantity(new BigDecimal("0.500"));
        mockJobLookup();
        mockStockLookup();
        mockStoreLookup();
        when(storeStockBalanceRepository.findForUpdate(2L, 1L)).thenReturn(Optional.of(balance));
        assertStatus(400, () -> service.addJobPart(createRequest(1.0)));
        assertQuantity("10.000", stockItem.getCurrentQuantity());
        assertQuantity("0.500", balance.getQuantity());
        verifyNoInteractions(transactionRepository);
        verify(repository, never()).saveAndFlush(any(ServiceJobPart.class));
    }

    @Test
    void pcsFractionalIssue_ShouldReject() {
        stockItem.setUnit("PCS");
        mockJobLookup();
        mockStockLookup();
        assertStatus(400, () -> service.addJobPart(createRequest(1.5)));
        verifyNoInteractions(storeLocationRepository, storeStockBalanceRepository, transactionRepository);
    }

    @Test
    void removeLegacyPartWithoutStore_ShouldRejectWithoutRestoring() {
        ServiceJobPart part = jobPart(1.0);
        part.setStoreLocation(null);
        when(repository.findServiceJobIdByPartId(50L))
                .thenReturn(Optional.of(100L));
        mockJobLookup();
        when(entityManager.find(ServiceJobPart.class, 50L, LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(part);
        assertStatus(409, () -> service.removeJobPart(50L));
        verifyNoInteractions(stockItemRepository, storeStockBalanceRepository, transactionRepository);
        verify(repository, never()).delete(any(ServiceJobPart.class));
    }

    @Test
    void removePartWhenOriginalBalanceMissing_ShouldReject() {
        ServiceJobPart part = jobPart(1.0);
        when(repository.findServiceJobIdByPartId(50L))
                .thenReturn(Optional.of(100L));
        mockJobLookup();
        when(entityManager.find(ServiceJobPart.class, 50L, LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(part);
        mockOriginalIssue(part);
        mockStockLookup();
        when(storeStockBalanceRepository.findForUpdate(2L, 1L)).thenReturn(Optional.empty());
        assertStatus(409, () -> service.removeJobPart(50L));
        assertQuantity("10.000", stockItem.getCurrentQuantity());
        verify(repository, never()).delete(any(ServiceJobPart.class));
        verify(transactionRepository, never()).save(any(StockTransaction.class));
    }

    @Test
    void restoreShouldReturnToOriginalStoreEvenWhenInactive() {
        store.setActive(false);
        stockItem.setCurrentQuantity(new BigDecimal("8.000"));
        balance.setQuantity(new BigDecimal("4.000"));
        ServiceJobPart part = jobPart(2.0);
        mockRemoval(part);
        mockConsistentBalances();
        service.removeJobPart(50L);
        assertQuantity("10.000", stockItem.getCurrentQuantity());
        assertQuantity("6.000", balance.getQuantity());
        verify(repository).delete(part);
    }

    @Test
    void addPartToCompletedJob_ShouldRejectWithoutChangingStock() {
        job.setStatus(ServiceJob.JobStatus.COMPLETED);
        mockJobLookup();
        assertStatus(409, () -> service.addJobPart(createRequest(2.0)));
        assertQuantity("10.000", stockItem.getCurrentQuantity());
        assertQuantity("6.000", balance.getQuantity());
        verifyNoInteractions(repository, stockItemRepository,
                storeStockBalanceRepository, transactionRepository);
    }

    @Test
    void removePartFromClosedJob_ShouldRejectWithoutRestoringStock() {
        job.setStatus(ServiceJob.JobStatus.CLOSED);
        when(repository.findServiceJobIdByPartId(50L)).thenReturn(Optional.of(100L));
        mockJobLookup();
        assertStatus(409, () -> service.removeJobPart(50L));
        verifyNoInteractions(entityManager, stockItemRepository,
                storeStockBalanceRepository, transactionRepository);
        verify(repository, never()).delete(any(ServiceJobPart.class));
    }

    @Test
    void addPartToCancelledJob_ShouldReject() {
        job.setStatus(ServiceJob.JobStatus.CANCELLED);
        mockJobLookup();
        assertStatus(409, () -> service.addJobPart(createRequest(1.0)));
        verifyNoInteractions(repository, stockItemRepository,
                storeStockBalanceRepository, transactionRepository);
    }

    @Test
    void removePartAfterConcurrentRemoval_ShouldReject() {
        when(repository.findServiceJobIdByPartId(50L)).thenReturn(Optional.of(100L));
        mockJobLookup();
        when(entityManager.find(ServiceJobPart.class, 50L, LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(null);
        assertStatus(404, () -> service.removeJobPart(50L));
        verifyNoInteractions(stockItemRepository, storeStockBalanceRepository,
                transactionRepository);
    }

    @Test
    void removePartWithChangedParent_ShouldReject() {
        ServiceJobPart part = jobPart(1.0);
        ServiceJob otherJob = new ServiceJob();
        otherJob.setId(200L);
        part.setServiceJob(otherJob);
        when(repository.findServiceJobIdByPartId(50L)).thenReturn(Optional.of(100L));
        mockJobLookup();
        when(entityManager.find(ServiceJobPart.class, 50L, LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(part);
        assertStatus(409, () -> service.removeJobPart(50L));
        verifyNoInteractions(stockItemRepository, storeStockBalanceRepository,
                transactionRepository);
    }

    private StockTransaction validIssue() {
        StockTransaction transaction = new StockTransaction();
        transaction.setStockItem(stockItem);
        transaction.setStoreLocation(store);
        transaction.setTransactionType(StockTransactionType.STOCK_OUT);
        transaction.setQuantity(new BigDecimal("2.000"));
        transaction.setQuantityBefore(new BigDecimal("12.000"));
        transaction.setQuantityAfter(new BigDecimal("10.000"));
        transaction.setReferenceType("JOB_PART");
        transaction.setReferenceId(50L);
        return transaction;
    }

    private void mockFinalization(List<StockTransaction> transactions) {
        mockJobLookup();
        when(repository.findByServiceJobId(100L)).thenReturn(List.of(jobPart(2.0)));
        when(transactionRepository.findByReferenceTypeAndReferenceId("JOB_PART", 50L))
                .thenReturn(transactions);
    }

    @Test
    void finalizationWithValidIssue_ShouldNotDeductAgain() {
        mockFinalization(List.of(validIssue()));
        assertDoesNotThrow(() -> service.validateStockFinalization(100L));
        assertQuantity("10.000", stockItem.getCurrentQuantity());
        assertQuantity("6.000", balance.getQuantity());
        verifyNoInteractions(stockItemRepository, storeStockBalanceRepository);
        verify(transactionRepository, never()).save(any(StockTransaction.class));
    }

    @Test
    void finalizationWithoutParts_ShouldSucceed() {
        mockJobLookup();
        when(repository.findByServiceJobId(100L)).thenReturn(List.of());
        assertDoesNotThrow(() -> service.validateStockFinalization(100L));
        verifyNoInteractions(transactionRepository, stockItemRepository,
                storeStockBalanceRepository);
    }

    @Test
    void finalizationWithMissingIssue_ShouldReject() {
        mockFinalization(List.of());
        assertStatus(409, () -> service.validateStockFinalization(100L));
    }

    @Test
    void finalizationWithDuplicateIssues_ShouldReject() {
        mockFinalization(List.of(validIssue(), validIssue()));
        assertStatus(409, () -> service.validateStockFinalization(100L));
    }

    @Test
    void finalizationWithWrongQuantity_ShouldReject() {
        StockTransaction transaction = validIssue();
        transaction.setQuantity(new BigDecimal("3.000"));
        mockFinalization(List.of(transaction));
        assertStatus(409, () -> service.validateStockFinalization(100L));
    }

    @Test
    void finalizationWithWrongStore_ShouldReject() {
        StockTransaction transaction = validIssue();
        StoreLocation otherStore = new StoreLocation();
        ReflectionTestUtils.setField(otherStore, "id", 3L);
        transaction.setStoreLocation(otherStore);
        mockFinalization(List.of(transaction));
        assertStatus(409, () -> service.validateStockFinalization(100L));
    }

    @Test
    void finalizationWithWrongTransactionType_ShouldReject() {
        StockTransaction transaction = validIssue();
        transaction.setTransactionType(StockTransactionType.STOCK_IN);
        mockFinalization(List.of(transaction));
        assertStatus(409, () -> service.validateStockFinalization(100L));
    }

    @Test
    void finalizationWithInvalidBalanceCalculation_ShouldReject() {
        StockTransaction transaction = validIssue();
        transaction.setQuantityAfter(new BigDecimal("9.000"));
        mockFinalization(List.of(transaction));
        assertStatus(409, () -> service.validateStockFinalization(100L));
    }
    @Test
    void finalizationWithMissingJobPartId_ShouldReject() {

        ServiceJobPart part = jobPart(2.0);
        part.setId(null);

        mockJobLookup();

        when(repository.findByServiceJobId(100L))
                .thenReturn(List.of(part));

        assertStatus(409,
                () -> service.validateStockFinalization(100L));

        verifyNoInteractions(
                transactionRepository,
                stockItemRepository,
                storeStockBalanceRepository);
    }

    @Test
    void finalizationWithMissingStoreId_ShouldReject() {

        ServiceJobPart part = jobPart(2.0);

        StoreLocation invalidStore = new StoreLocation();
        part.setStoreLocation(invalidStore);

        mockJobLookup();

        when(repository.findByServiceJobId(100L))
                .thenReturn(List.of(part));

        assertStatus(409,
                () -> service.validateStockFinalization(100L));

        verifyNoInteractions(
                transactionRepository,
                stockItemRepository,
                storeStockBalanceRepository);
    }
    private void assertRemovalRejectedForLedger(List<StockTransaction> movements) {
        ServiceJobPart part = jobPart(2.0);
        when(repository.findServiceJobIdByPartId(50L)).thenReturn(Optional.of(100L));
        mockJobLookup();
        when(entityManager.find(ServiceJobPart.class, 50L, LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(part);
        when(transactionRepository.findByReferenceTypeAndReferenceId("JOB_PART", 50L))
                .thenReturn(movements);
        assertStatus(409, () -> service.removeJobPart(50L));
        assertQuantity("10.000", stockItem.getCurrentQuantity());
        assertQuantity("6.000", balance.getQuantity());
        verifyNoInteractions(stockItemRepository, storeStockBalanceRepository);
        verify(transactionRepository, never()).save(any(StockTransaction.class));
        verify(repository, never()).delete(any(ServiceJobPart.class));
    }

    @Test
    void removalWithMissingIssue_ShouldReject() {
        assertRemovalRejectedForLedger(List.of());
    }

    @Test
    void removalWithDuplicateIssues_ShouldReject() {
        assertRemovalRejectedForLedger(List.of(validIssue(), validIssue()));
    }

    @Test
    void removalWithPreviousRestoration_ShouldReject() {
        StockTransaction restored = validIssue();
        restored.setTransactionType(StockTransactionType.STOCK_IN);
        assertRemovalRejectedForLedger(List.of(validIssue(), restored));
    }

    @Test
    void removalWithWrongItem_ShouldReject() {
        StockTransaction issue = validIssue();
        StockItem other = new StockItem();
        other.setId(99L);
        issue.setStockItem(other);
        assertRemovalRejectedForLedger(List.of(issue));
    }

    @Test
    void removalWithWrongStore_ShouldReject() {
        StockTransaction issue = validIssue();
        StoreLocation other = new StoreLocation();
        ReflectionTestUtils.setField(other, "id", 99L);
        issue.setStoreLocation(other);
        assertRemovalRejectedForLedger(List.of(issue));
    }

    @Test
    void removalWithWrongQuantity_ShouldReject() {
        StockTransaction issue = validIssue();
        issue.setQuantity(new BigDecimal("3.000"));
        assertRemovalRejectedForLedger(List.of(issue));
    }

    @Test
    void removalWithInvalidArithmetic_ShouldReject() {
        StockTransaction issue = validIssue();
        issue.setQuantityAfter(new BigDecimal("9.000"));
        assertRemovalRejectedForLedger(List.of(issue));
    }

    @Test
    void removalWithWrongReference_ShouldReject() {
        StockTransaction issue = validIssue();
        issue.setReferenceId(99L);
        assertRemovalRejectedForLedger(List.of(issue));
    }

    @Test
    void removalWithOnlyRestoration_ShouldReject() {
        StockTransaction issue = validIssue();
        issue.setTransactionType(StockTransactionType.STOCK_IN);
        assertRemovalRejectedForLedger(List.of(issue));
    }


    @Test
    void issueWithGlobalStoreMismatch_ShouldRejectBeforeWrites() {
        mockJobLookup();
        mockStockLookup();
        mockStoreLookup();
        when(storeStockBalanceRepository.findForUpdate(2L, 1L)).thenReturn(Optional.of(balance));
        when(storeStockBalanceRepository.findByStockItemId(1L)).thenReturn(List.of(balance));
        assertStatus(409, () -> service.addJobPart(createRequest(1.0)));
        assertQuantity("10.000", stockItem.getCurrentQuantity());
        assertQuantity("6.000", balance.getQuantity());
        verify(repository, never()).saveAndFlush(any(ServiceJobPart.class));
        verify(stockItemRepository, never()).saveAndFlush(any(StockItem.class));
        verify(storeStockBalanceRepository, never()).saveAndFlush(any(StoreStockBalance.class));
        verifyNoInteractions(transactionRepository);
    }

    @Test
    void restoreWithGlobalStoreMismatch_ShouldRejectBeforeWrites() {
        ServiceJobPart part = jobPart(1.0);
        mockRemoval(part);
        when(storeStockBalanceRepository.findByStockItemId(1L)).thenReturn(List.of(balance));
        assertStatus(409, () -> service.removeJobPart(50L));
        assertQuantity("10.000", stockItem.getCurrentQuantity());
        assertQuantity("6.000", balance.getQuantity());
        verify(repository, never()).delete(any(ServiceJobPart.class));
        verify(stockItemRepository, never()).saveAndFlush(any(StockItem.class));
        verify(storeStockBalanceRepository, never()).saveAndFlush(any(StoreStockBalance.class));
        verify(transactionRepository, never()).save(any(StockTransaction.class));
    }

    @Test
    void issueWithInvalidOtherStoreBalance_ShouldRejectBeforeWrites() {
        mockJobLookup();
        mockStockLookup();
        mockStoreLookup();
        when(storeStockBalanceRepository.findForUpdate(2L, 1L)).thenReturn(Optional.of(balance));
        when(storeStockBalanceRepository.findByStockItemId(1L))
                .thenReturn(List.of(balance, otherBalance("-1")));
        assertStatus(409, () -> service.addJobPart(createRequest(1.0)));
        assertQuantity("10.000", stockItem.getCurrentQuantity());
        assertQuantity("6.000", balance.getQuantity());
        verify(repository, never()).saveAndFlush(any(ServiceJobPart.class));
        verify(stockItemRepository, never()).saveAndFlush(any(StockItem.class));
        verify(storeStockBalanceRepository, never()).saveAndFlush(any(StoreStockBalance.class));
        verifyNoInteractions(transactionRepository);
    }

    @Test
    void manipulatedClientPrices_ShouldPersistLockedCataloguePrice() {
        mockAddPart();
        mockConsistentBalances();
        ServiceJobPartDTO request = createRequest(2.0);
        request.setUnitPrice(new BigDecimal("0.01"));
        request.setTotalAmount(new BigDecimal("0.02"));

        ServiceJobPartDTO result = service.addJobPart(request);

        ArgumentCaptor<ServiceJobPart> captor = ArgumentCaptor.forClass(ServiceJobPart.class);
        verify(repository).saveAndFlush(captor.capture());
        assertEquals(new BigDecimal("1250.50"), captor.getValue().getUnitPrice());
        assertEquals(new BigDecimal("2501.00"), captor.getValue().getTotalAmount());
        assertEquals(new BigDecimal("1250.50"), result.getUnitPrice());
        assertEquals(new BigDecimal("2501.00"), result.getTotalAmount());
        assertQuantity("8.000", stockItem.getCurrentQuantity());
        assertQuantity("4.000", balance.getQuantity());
    }

    @Test
    void absentClientPrices_ShouldStillCalculateServerTotal() {
        mockAddPart();
        mockConsistentBalances();
        ServiceJobPartDTO result = service.addJobPart(createRequest(1.0));
        assertEquals(new BigDecimal("1250.50"), result.getUnitPrice());
        assertEquals(new BigDecimal("1250.50"), result.getTotalAmount());
    }

    @Test
    void fractionalIssue_ShouldCalculateRoundedServerTotal() {
        mockAddPart();
        mockConsistentBalances();
        ServiceJobPartDTO result = service.addJobPart(createRequest(2.375));
        assertEquals(new BigDecimal("2969.94"), result.getTotalAmount());
        assertQuantity("7.625", stockItem.getCurrentQuantity());
        assertQuantity("3.625", balance.getQuantity());
    }

    @Test
    void halfCentBoundary_ShouldRoundUp() {
        stockItem.setSellingPrice(new BigDecimal("1.00"));
        mockAddPart();
        mockConsistentBalances();
        ServiceJobPartDTO result = service.addJobPart(createRequest(0.005));
        assertEquals(new BigDecimal("0.01"), result.getTotalAmount());
        assertQuantity("9.995", stockItem.getCurrentQuantity());
        assertQuantity("5.995", balance.getQuantity());
    }

    @Test
    void cataloguePriceChange_ShouldNotRepricePreviouslyAcceptedPart() {
        mockAddPart();
        mockConsistentBalances();
        service.addJobPart(createRequest(2.0));
        ArgumentCaptor<ServiceJobPart> captor = ArgumentCaptor.forClass(ServiceJobPart.class);
        verify(repository).saveAndFlush(captor.capture());
        ServiceJobPart accepted = captor.getValue();
        stockItem.setSellingPrice(new BigDecimal("9999.99"));
        when(repository.findByServiceJobId(100L)).thenReturn(List.of(accepted));

        ServiceJobPartDTO result = service.getPartsByJobId(100L).get(0);
        assertEquals(new BigDecimal("1250.50"), result.getUnitPrice());
        assertEquals(new BigDecimal("2501.00"), result.getTotalAmount());
        verify(stockItemRepository, times(1)).findByIdForUpdate(1L);
    }

    private void mockPricingValidationLookups() {
        mockJobLookup();
        mockStockLookup();
        mockStoreLookup();
        when(storeStockBalanceRepository.findForUpdate(2L, 1L))
                .thenReturn(Optional.of(balance));
    }

    private void assertPricingRejectedWithoutWrites(double quantity) {
        BigDecimal globalBefore = stockItem.getCurrentQuantity();
        BigDecimal storeBefore = balance.getQuantity();
        assertStatus(400, () -> service.addJobPart(createRequest(quantity)));
        assertEquals(globalBefore, stockItem.getCurrentQuantity());
        assertEquals(storeBefore, balance.getQuantity());
        verify(repository, never()).saveAndFlush(any(ServiceJobPart.class));
        verify(stockItemRepository, never()).saveAndFlush(any(StockItem.class));
        verify(storeStockBalanceRepository, never()).saveAndFlush(any(StoreStockBalance.class));
        verifyNoInteractions(transactionRepository);
    }

    @Test
    void missingCataloguePrice_ShouldRejectBeforeWrites() {
        stockItem.setSellingPrice(null);
        mockPricingValidationLookups();
        mockConsistentBalances();
        assertPricingRejectedWithoutWrites(1.0);
    }

    @Test
    void negativeCataloguePrice_ShouldRejectBeforeWrites() {
        stockItem.setSellingPrice(new BigDecimal("-1.00"));
        mockPricingValidationLookups();
        mockConsistentBalances();
        assertPricingRejectedWithoutWrites(1.0);
    }

    @Test
    void excessiveCataloguePricePrecision_ShouldRejectBeforeWrites() {
        stockItem.setSellingPrice(new BigDecimal("1.001"));
        mockPricingValidationLookups();
        mockConsistentBalances();
        assertPricingRejectedWithoutWrites(1.0);
    }

    @Test
    void cataloguePriceOverflow_ShouldRejectBeforeWrites() {
        stockItem.setSellingPrice(new BigDecimal("10000000000.00"));
        mockPricingValidationLookups();
        mockConsistentBalances();
        assertPricingRejectedWithoutWrites(1.0);
    }

    @Test
    void lineTotalOverflow_ShouldRejectBeforeWrites() {
        stockItem.setSellingPrice(new BigDecimal("9999999999.99"));
        stockItem.setCurrentQuantity(new BigDecimal("20000000.000"));
        balance.setQuantity(new BigDecimal("20000000.000"));
        mockPricingValidationLookups();
        when(storeStockBalanceRepository.findByStockItemId(1L))
                .thenReturn(List.of(balance));
        assertPricingRejectedWithoutWrites(20000000.0);
    }
    @Test
    void acceptsDescriptionSnapshotWith255Characters() {

        String description = "A".repeat(255);

        stockItem.setItemName(description);
        stockItem.setSellingPrice(new BigDecimal("1500.00"));

        mockAddPart();

        balance.setQuantity(new BigDecimal("10.000"));

        when(storeStockBalanceRepository.findByStockItemId(1L))
                .thenReturn(List.of(balance));

        var result = service.addJobPart(createRequest(1.0));

        assertEquals(description, result.getPartDescriptionSnapshot());
    }

    @Test
    void rejectsDescriptionSnapshotWith256Characters() {

        assertInvalidDescriptionSnapshot("A".repeat(256));
    }

    @Test
    void rejectsMissingDescriptionSnapshot() {

        assertInvalidDescriptionSnapshot(null);
    }

    @Test
    void rejectsBlankDescriptionSnapshot() {

        assertInvalidDescriptionSnapshot("   ");
    }

    private void assertInvalidDescriptionSnapshot(String description) {

        stockItem.setItemName(description);
        stockItem.setSellingPrice(new BigDecimal("1500.00"));

        balance.setQuantity(new BigDecimal("10.000"));

        mockJobLookup();
        mockStockLookup();
        mockStoreLookup();

        when(storeStockBalanceRepository.findForUpdate(2L, 1L))
                .thenReturn(Optional.of(balance));

        when(storeStockBalanceRepository.findByStockItemId(1L))
                .thenReturn(List.of(balance));

        var error = assertThrows(
                ResponseStatusException.class,
                () -> service.addJobPart(createRequest(1.0))
        );

        assertEquals(409, error.getStatusCode().value());

        assertEquals(
                "Stock item has an invalid description for billing",
                error.getReason()
        );

        assertQuantity("10.000", stockItem.getCurrentQuantity());
        assertQuantity("10.000", balance.getQuantity());

        verifyNoInteractions(repository, transactionRepository);
    }
}
