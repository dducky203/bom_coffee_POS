package com.bomcoffee.pos.product.service.impl;

import com.bomcoffee.pos.common.exception.BusinessException;
import com.bomcoffee.pos.common.exception.ResourceNotFoundException;
import com.bomcoffee.pos.product.controller.ToppingController.ToppingRequest;
import com.bomcoffee.pos.product.entity.Topping;
import com.bomcoffee.pos.product.repository.ToppingRepository;
import com.bomcoffee.pos.product.service.ToppingService;
import com.bomcoffee.pos.notification.NotificationService;
import com.bomcoffee.pos.qr.QrCatalogUsage;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional
public class ToppingServiceImpl implements ToppingService {

    private final ToppingRepository toppingRepository;
    private final NotificationService notifications;
    private final QrCatalogUsage qrCatalogUsage;

    @Override
    public List<Topping> getAll(boolean includeInactive) {
        return includeInactive
                ? toppingRepository.findAllByOrderBySortOrderAsc()
                : toppingRepository.findByActiveTrueOrderBySortOrderAsc();
    }

    @Override
    public Topping create(ToppingRequest request) {
        validate(request);
        Topping topping = Topping.builder()
                .name(request.getName().trim())
                .extraPrice(request.getExtraPrice())
                .defaultTopping(Boolean.TRUE.equals(request.getDefaultTopping()))
                .active(request.getActive() == null || request.getActive())
                .sortOrder(request.getSortOrder() != null ? request.getSortOrder() : 0)
                .build();
        Topping saved = toppingRepository.save(topping);
        notifications.broadcastQrMenuUpdate();
        return saved;
    }

    @Override
    public Topping update(Long id, ToppingRequest request) {
        validate(request);
        Topping topping = toppingRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Topping", id));
        topping.setName(request.getName().trim());
        topping.setExtraPrice(request.getExtraPrice());
        if (request.getDefaultTopping() != null) topping.setDefaultTopping(request.getDefaultTopping());
        if (request.getActive() != null) topping.setActive(request.getActive());
        if (request.getSortOrder() != null) topping.setSortOrder(request.getSortOrder());
        Topping saved = toppingRepository.save(topping);
        notifications.broadcastQrMenuUpdate();
        return saved;
    }

    @Override
    public void delete(Long id) {
        setActive(id, false);
    }

    @Override
    public void setActive(Long id, boolean active) {
        Topping topping = toppingRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Topping", id));
        topping.setActive(active);
        toppingRepository.save(topping);
        notifications.broadcastQrMenuUpdate();
    }

    @Override
    public void deletePermanently(Long id) {
        Topping topping = toppingRepository.findForDeletion(id)
                .orElseThrow(() -> new ResourceNotFoundException("Topping", id));
        if (qrCatalogUsage.pendingRequestUsesTopping(id)) {
            throw new BusinessException("Topping đang có trong yêu cầu QR chờ duyệt. Hãy xử lý yêu cầu đó trước khi xóa.", "CATALOG_ENTRY_IN_USE");
        }
        toppingRepository.delete(topping);
        toppingRepository.flush();
        notifications.broadcastQrMenuUpdate();
    }

    private void validate(ToppingRequest request) {
        if (request.getName() == null || request.getName().isBlank()) {
            throw new BusinessException("Tên topping là bắt buộc", "INVALID_TOPPING");
        }
        if (request.getExtraPrice() == null || request.getExtraPrice().compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException("Giá topping không hợp lệ", "INVALID_TOPPING_PRICE");
        }
    }
}
