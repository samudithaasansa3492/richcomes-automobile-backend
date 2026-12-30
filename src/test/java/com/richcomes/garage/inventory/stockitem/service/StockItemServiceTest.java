package com.richcomes.garage.inventory.stockitem.service;
import com.richcomes.garage.inventory.stockitem.service.StockItemService;

import com.richcomes.garage.inventory.category.entity.StockCategory;
import com.richcomes.garage.inventory.category.repository.StockCategoryRepository;
import com.richcomes.garage.inventory.stockitem.dto.request.StockItemRequest;
import com.richcomes.garage.inventory.stockitem.entity.StockItem;
import com.richcomes.garage.inventory.stockitem.repository.StockItemRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StockItemServiceTest {
    @Mock private StockItemRepository itemRepository;
    @Mock private StockCategoryRepository categoryRepository;
    private StockItemService service;
    private StockItem item;
    private StockCategory category;
    private StockItemRequest request;

    @BeforeEach
    void setUp() {
        service = new StockItemService(itemRepository, categoryRepository);
        category = new StockCategory();
        category.setId(2L);
        category.setName("Filters");
        item = new StockItem();
        item.setId(1L);
        item.setItemCode("STK001");
        item.setItemName("Oil Filter");
        item.setCategory(category);
        item.setCurrentQuantity(new BigDecimal("10.000"));
        request = new StockItemRequest();
        request.setItemCode("STK001");
        request.setItemName("Updated Filter");
        request.setCategoryId(2L);
        request.setUnit("PCS");
        request.setReorderLevel(new BigDecimal("5"));
        request.setUnitCost(new BigDecimal("800.00"));
        request.setSellingPrice(new BigDecimal("1000.00"));
    }

    @Test
    void updateUsesLockedLookupAndPreservesQuantity() {
        when(itemRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(item));
        when(itemRepository.findByItemCode("STK001")).thenReturn(Optional.of(item));
        when(categoryRepository.findById(2L)).thenReturn(Optional.of(category));
        when(itemRepository.save(item)).thenReturn(item);
        service.updateItem(1L, request);
        verify(itemRepository).findByIdForUpdate(1L);
        verify(itemRepository, never()).findById(1L);
        verify(itemRepository).save(item);
        assertEquals(new BigDecimal("10.000"), item.getCurrentQuantity());
        assertEquals(new BigDecimal("1000.00"), item.getSellingPrice());
        assertEquals("Updated Filter", item.getItemName());
    }

    @Test
    void deactivateUsesLockedLookup() {
        when(itemRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(item));
        service.deactivateItem(1L);
        assertFalse(item.isActive());
        verify(itemRepository).findByIdForUpdate(1L);
        verify(itemRepository, never()).findById(1L);
        verify(itemRepository).save(item);
    }

    @Test
    void activateUsesLockedLookup() {
        item.setActive(false);
        when(itemRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(item));
        service.activateItem(1L);
        assertTrue(item.isActive());
        verify(itemRepository).findByIdForUpdate(1L);
        verify(itemRepository, never()).findById(1L);
        verify(itemRepository).save(item);
    }

    @Test
    void inactiveCategoryPreventsActivation() {
        item.setActive(false);
        category.setActive(false);
        when(itemRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(item));
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.activateItem(1L));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        assertFalse(item.isActive());
        verify(itemRepository, never()).save(any());
    }

    @Test
    void unitChangeWithStockIsRejectedUnderLock() {
        request.setUnit("L");
        when(itemRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(item));
        when(itemRepository.findByItemCode("STK001")).thenReturn(Optional.of(item));
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.updateItem(1L, request));
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        assertEquals("PCS", item.getUnit());
        assertEquals(new BigDecimal("10.000"), item.getCurrentQuantity());
        verify(itemRepository, never()).save(any());
    }

    @Test
    void missingItemRejectsMutation() {
        when(itemRepository.findByIdForUpdate(1L)).thenReturn(Optional.empty());
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.deactivateItem(1L));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
        verify(itemRepository, never()).save(any());
    }

    @Test
    void readUsesOrdinaryLookup() {
        when(itemRepository.findById(1L)).thenReturn(Optional.of(item));
        service.getItemById(1L);
        verify(itemRepository).findById(1L);
        verify(itemRepository, never()).findByIdForUpdate(anyLong());
    }
}
