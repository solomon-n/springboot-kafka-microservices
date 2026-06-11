package net.javaguides.identity_service.config;

import lombok.RequiredArgsConstructor;
import net.javaguides.identity_service.entity.Permission;
import net.javaguides.identity_service.entity.Role;
import net.javaguides.identity_service.entity.UserCredential;
import net.javaguides.identity_service.enums.EPermission;
import net.javaguides.identity_service.enums.ERole;
import net.javaguides.identity_service.repository.PermissionRepository;
import net.javaguides.identity_service.repository.RoleRepository;
import net.javaguides.identity_service.repository.UserCredentialRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class RoleDataInitializer implements CommandLineRunner {

    private final RoleRepository roleRepository;
    private final PermissionRepository permissionRepository;
    private final UserCredentialRepository userCredentialRepository;

    @Override
    @Transactional
    public void run(String... args) {
        for (ERole roleName : ERole.values()) {
            roleRepository.findByName(roleName)
                    .orElseGet(() -> roleRepository.save(new Role(null, roleName)));
        }

        for (EPermission permissionName : EPermission.values()) {
            permissionRepository.findByName(permissionName)
                    .orElseGet(() -> permissionRepository.save(new Permission(null, permissionName)));
        }

        for (UserCredential user : userCredentialRepository.findAll()) {
            Set<Permission> rolePermissions = resolvePermissions(user.getRoles());
            if (!user.getPermissions().containsAll(rolePermissions)) {
                user.getPermissions().addAll(rolePermissions);
                userCredentialRepository.save(user);
            }
        }
    }

    private Set<Permission> resolvePermissions(Set<Role> roles) {
        Set<EPermission> permissionNames = new HashSet<>();

        for (Role role : roles) {
            switch (role.getName()) {
                case ADMINISTRATOR -> permissionNames.addAll(Set.of(EPermission.values()));
                case EMPLOYEE -> permissionNames.addAll(Set.of(
                        EPermission.MANAGE_PRODUCTS,
                        EPermission.MANAGE_INVENTORY,
                        EPermission.PROCESS_ORDERS,
                        EPermission.CANCEL_ORDERS,
                        EPermission.MANAGE_RETURNS,
                        EPermission.VIEW_ALL_ORDERS,
                        EPermission.RESPOND_TO_CUSTOMER_QUERIES,
                        EPermission.MANAGE_PROMOTIONS
                ));
                case CUSTOMER -> permissionNames.addAll(Set.of(
                        EPermission.VIEW_PRODUCTS,
                        EPermission.SEARCH_PRODUCTS,
                        EPermission.PLACE_ORDERS,
                        EPermission.VIEW_OWN_ORDERS,
                        EPermission.RATE_PRODUCT,
                        EPermission.EDIT_OWN_PROFILE
                ));
            }
        }

        Set<Permission> permissions = new HashSet<>();
        for (EPermission permissionName : permissionNames) {
            Permission permission = permissionRepository.findByName(permissionName)
                    .orElseThrow(() -> new IllegalStateException("Permission not found: " + permissionName));
            permissions.add(permission);
        }

        return permissions;
    }
}
