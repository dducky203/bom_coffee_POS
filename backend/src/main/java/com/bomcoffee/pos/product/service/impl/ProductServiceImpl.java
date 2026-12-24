package com.bomcoffee.pos.product.service.impl;

import com.bomcoffee.pos.category.entity.Category;
import com.bomcoffee.pos.category.repository.CategoryRepository;
import com.bomcoffee.pos.common.exception.BusinessException;
import com.bomcoffee.pos.common.exception.ResourceNotFoundException;
import com.bomcoffee.pos.order.repository.OrderItemRepository;
import com.bomcoffee.pos.product.controller.ProductController.ProductRequest;
import com.bomcoffee.pos.product.entity.Product;
import com.bomcoffee.pos.product.entity.ProductOptionGroup;
import com.bomcoffee.pos.product.repository.ProductRepository;
import com.bomcoffee.pos.product.service.ProductService;
import com.bomcoffee.pos.qr.QrCatalogUsage;
import com.bomcoffee.pos.upload.CloudinaryService;
import com.bomcoffee.pos.notification.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional
public class ProductServiceImpl implements ProductService {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final OrderItemRepository orderItems;
    private final QrCatalogUsage qrCatalogUsage;
    private final CloudinaryService cloudinaryService;
    private final NotificationService notifications;

    @Override
    public List<Product> getAllProducts(Long categoryId, boolean includeInactive) {
        List<Product> products;
        if (categoryId != null) {
            products = includeInactive
                    ? productRepository.findByCategoryId(categoryId)
                    : productRepository.findByCategoryIdAndActiveTrue(categoryId);
        } else {
            products = includeInactive ? productRepository.findAll() : productRepository.findByActiveTrue();
        }
        return products;
    }

    @Override
    public Product getProductById(Long id) {
        return productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product", id));
    }

    @Override
    public Product createProduct(ProductRequest req) {
        if (req.getName() == null || req.getName().isBlank() || req.getCategoryId() == null || req.getBasePrice() == null) {
            throw new BusinessException("Tên món, danh mục và giá là bắt buộc", "INVALID_PRODUCT");
        }
        Category category = categoryRepository.findById(req.getCategoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Category", req.getCategoryId()));
        Product product = Product.builder()
                .category(category)
                .name(req.getName())
                .description(req.getDescription())
                .imageUrl(req.getImageUrl())
                .basePrice(req.getBasePrice())
                .active(req.getActive() == null || req.getActive())
                .soldOut(Boolean.TRUE.equals(req.getSoldOut()))
                .hasDrinkOptions(req.getHasDrinkOptions() == null || req.getHasDrinkOptions())
                .optionGroup(ProductOptionGroup.normalize(req.getOptionGroup(), null))
                .build();
        Product saved = productRepository.save(product);
        notifications.broadcastQrMenuUpdate();
        return saved;
    }

    @Override
    public Product updateProduct(Long id, ProductRequest req) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product", id));
        product.setOptionGroup(ProductOptionGroup.normalize(req.getOptionGroup(), product.getOptionGroup()));
        if (req.getCategoryId() != null) {
            Category category = categoryRepository.findById(req.getCategoryId())
                    .orElseThrow(() -> new ResourceNotFoundException("Category", req.getCategoryId()));
            product.setCategory(category);
        }
        if (req.getName() != null) product.setName(req.getName());
        if (req.getBasePrice() != null) product.setBasePrice(req.getBasePrice());

        // Handle image update/removal
        String newImageUrl = req.getImageUrl();
        if (newImageUrl != null && newImageUrl.isBlank()) {
            newImageUrl = null;
        }
        if (product.getImageUrl() != null && !product.getImageUrl().equals(newImageUrl)) {
            cloudinaryService.deleteImage(product.getImageUrl());
        }
        product.setImageUrl(newImageUrl);

        if (req.getDescription() != null) product.setDescription(req.getDescription());
        if (req.getActive() != null) product.setActive(req.getActive());
        if (req.getSoldOut() != null) product.setSoldOut(req.getSoldOut());
        if (req.getHasDrinkOptions() != null) product.setHasDrinkOptions(req.getHasDrinkOptions());
        Product saved = productRepository.save(product);
        notifications.broadcastQrMenuUpdate();
        return saved;
    }

    @Override
    public void deleteProduct(Long id) {
        setActive(id, false);
    }

    @Override
    public void setActive(Long id, boolean active) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product", id));
        product.setActive(active);
        productRepository.save(product);
        notifications.broadcastQrMenuUpdate();
    }

    @Override
    public void deleteProductPermanently(Long id) {
        Product product = productRepository.findForDeletion(id)
                .orElseThrow(() -> new ResourceNotFoundException("Món", id));
        if (orderItems.existsByProduct_Id(id) || qrCatalogUsage.referencesProduct(id)) throw productInUse();
        try {
            productRepository.delete(product);
            productRepository.flush();
        } catch (DataIntegrityViolationException ex) {
            throw productInUse();
        }
        notifications.broadcastQrMenuUpdate();
    }

    private BusinessException productInUse() {
        return new BusinessException("Món này đã có trong đơn hàng hoặc yêu cầu QR. Hãy ẩn món để giữ lịch sử bán hàng.", "CATALOG_ENTRY_IN_USE");
    }
}
