package com.bomcoffee.pos.product.repository;

import com.bomcoffee.pos.product.entity.Topping;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.Collection;

@Repository
public interface ToppingRepository extends JpaRepository<Topping, Long> {
    List<Topping> findByActiveTrueOrderBySortOrderAsc();
    List<Topping> findAllByOrderBySortOrderAsc();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Topping t where t.id = :id")
    Optional<Topping> findForDeletion(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select t from Topping t where t.id in :ids and t.active = true")
    List<Topping> findActiveForOrder(@Param("ids") Collection<Long> ids);
}
