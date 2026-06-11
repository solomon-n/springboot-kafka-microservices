package net.javaguides.identity_service.repository;

import net.javaguides.identity_service.entity.Permission;
import net.javaguides.identity_service.enums.EPermission;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PermissionRepository extends JpaRepository<Permission, Long> {
    Optional<Permission> findByName(EPermission name);
}
