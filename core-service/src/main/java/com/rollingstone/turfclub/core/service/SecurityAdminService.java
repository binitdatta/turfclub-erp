package com.rollingstone.turfclub.core.service;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rollingstone.turfclub.common.identity.AppUser;
import com.rollingstone.turfclub.common.identity.AppUserRepository;
import com.rollingstone.turfclub.common.persistence.Specs;
import com.rollingstone.turfclub.common.web.NotFoundException;
import com.rollingstone.turfclub.core.domain.AppRole;
import com.rollingstone.turfclub.core.domain.Permission;
import com.rollingstone.turfclub.core.domain.RolePermission;
import com.rollingstone.turfclub.core.domain.UserRole;
import com.rollingstone.turfclub.core.form.CodeDescriptionForm;
import com.rollingstone.turfclub.core.form.UserRoleForm;
import com.rollingstone.turfclub.core.repository.AppRoleRepository;
import com.rollingstone.turfclub.core.repository.PermissionRepository;
import com.rollingstone.turfclub.core.repository.RolePermissionRepository;
import com.rollingstone.turfclub.core.repository.UserRoleRepository;

/**
 * identity_security administration. Keycloak remains the source of truth for authentication and
 * the realm roles in tokens; these tables are the application's own record of roles, permissions
 * and entity-scoped assignments (used for reporting, segregation-of-duties reviews and audit).
 */
@Service
@Transactional(readOnly = true)
public class SecurityAdminService {

    private final AppUserRepository userRepository;
    private final AppRoleRepository roleRepository;
    private final PermissionRepository permissionRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final UserRoleRepository userRoleRepository;
    private final LegalEntityService legalEntityService;

    public SecurityAdminService(AppUserRepository userRepository, AppRoleRepository roleRepository,
                                PermissionRepository permissionRepository,
                                RolePermissionRepository rolePermissionRepository,
                                UserRoleRepository userRoleRepository, LegalEntityService legalEntityService) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.permissionRepository = permissionRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.userRoleRepository = userRoleRepository;
        this.legalEntityService = legalEntityService;
    }

    // ---------------- users ----------------
    public Page<AppUser> users(String q, Pageable pageable) {
        return userRepository.findAll(Specs.<AppUser>all().and(Specs.containsAny(q, "username", "externalSubject")), pageable);
    }

    public List<AppUser> allUsers(String q) {
        return userRepository.findAll(Specs.<AppUser>all().and(Specs.containsAny(q, "username", "externalSubject")));
    }

    public AppUser user(Long id) {
        return userRepository.findById(id).orElseThrow(() -> new NotFoundException("User " + id));
    }

    @Transactional
    public AppUser updateUser(Long id, Long expectedVersion, Long partyId, boolean enabled) {
        AppUser user = user(id);
        user.assertVersion(expectedVersion);
        user.setPartyId(partyId);
        user.setEnabled(enabled);
        return userRepository.save(user);
    }

    public List<UserRole> userRoles(Long userId) {
        return userRoleRepository.findByUserId(userId);
    }

    @Transactional
    public UserRole assignRole(Long userId, UserRoleForm form) {
        UserRole assignment = new UserRole();
        assignment.setUser(user(userId));
        assignment.setRole(role(form.getRoleId()));
        assignment.setEntity(legalEntityService.get(form.getEntityId()));
        assignment.setValidFrom(form.getValidFrom());
        assignment.setValidTo(form.getValidTo());
        return userRoleRepository.save(assignment);
    }

    @Transactional
    public void removeAssignment(Long userId, Long assignmentId) {
        UserRole assignment = userRoleRepository.findWithUser(assignmentId)
                .orElseThrow(() -> new NotFoundException("Role assignment " + assignmentId));
        if (!assignment.getUser().getId().equals(userId)) {
            throw new NotFoundException("Role assignment " + assignmentId);
        }
        userRoleRepository.delete(assignment);
    }

    // ---------------- roles & permissions ----------------
    public List<AppRole> roles() {
        return roleRepository.findAllByOrderByCode();
    }

    public AppRole role(Long id) {
        return roleRepository.findById(id).orElseThrow(() -> new NotFoundException("Role " + id));
    }

    public List<Permission> permissions() {
        return permissionRepository.findAllByOrderByCode();
    }

    public Permission permission(Long id) {
        return permissionRepository.findById(id).orElseThrow(() -> new NotFoundException("Permission " + id));
    }

    @Transactional
    public AppRole saveRole(CodeDescriptionForm form) {
        AppRole role = form.getId() == null ? new AppRole() : role(form.getId());
        role.assertVersion(form.getVersionNo());
        if (role.isNew()) {
            role.setCode(form.getCode());
        }
        role.setDescription(form.getDescription());
        return roleRepository.save(role);
    }

    @Transactional
    public Permission savePermission(CodeDescriptionForm form) {
        Permission permission = form.getId() == null ? new Permission() : permission(form.getId());
        permission.assertVersion(form.getVersionNo());
        if (permission.isNew()) {
            permission.setCode(form.getCode());
        }
        permission.setDescription(form.getDescription());
        return permissionRepository.save(permission);
    }

    /** roleId -> set of permissionIds, for the matrix screen. */
    public Map<Long, Set<Long>> matrix() {
        Map<Long, Set<Long>> matrix = new HashMap<>();
        for (RolePermission rp : rolePermissionRepository.findAllWithRelations()) {
            matrix.computeIfAbsent(rp.getRole().getId(), k -> new HashSet<>()).add(rp.getPermission().getId());
        }
        return matrix;
    }

    /** Grants or revokes one permission for one role. */
    @Transactional
    public boolean toggle(Long roleId, Long permissionId) {
        return rolePermissionRepository.findPair(roleId, permissionId)
                .map(existing -> {
                    rolePermissionRepository.delete(existing);
                    return false;
                })
                .orElseGet(() -> {
                    RolePermission rp = new RolePermission();
                    rp.setRole(role(roleId));
                    rp.setPermission(permission(permissionId));
                    rolePermissionRepository.save(rp);
                    return true;
                });
    }
}
