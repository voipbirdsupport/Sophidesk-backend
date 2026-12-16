package com.voipbird.omnicrm.service.impl;

import com.voipbird.omnicrm.dto.IdentityDtos.CatalogCreate;
import com.voipbird.omnicrm.dto.IdentityDtos.CatalogUpdate;
import com.voipbird.omnicrm.dto.IdentityDtos.CatalogView;
import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.model.Department;
import com.voipbird.omnicrm.repository.DepartmentRepository;
import com.voipbird.omnicrm.repository.UserRepository;
import com.voipbird.omnicrm.service.AuditService;
import com.voipbird.omnicrm.service.DepartmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DepartmentServiceImpl implements DepartmentService {
    private final DepartmentRepository repository;
    private final AuditService audit;
    private final UserRepository users;

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public CatalogView create(CatalogCreate r) {
        var m = new Department();
        m.setCode(r.code());
        m.setName(r.name().trim());
        m.setDescription(r.description());
        repository.saveAndFlush(m);
        audit.record("CREATE", "DEPARTMENT", m.getId());
        return view(m);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('DEPARTMENTS:READ')")
    public CatalogView get(UUID id) {
        return view(require(id));
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('DEPARTMENTS:READ')")
    public PageResponse<CatalogView> list(int page, int size) {
        return PageResponse.from(repository.findAll(PageRequest.of(page, size, Sort.by("code"))).map(this::view));
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public CatalogView update(UUID id, CatalogUpdate r) {
        var m = require(id);
        if (m.getVersion() != r.version()) throw ApiException.conflict("Record changed; reload before updating");
        m.setName(r.name().trim());
        m.setDescription(r.description());
        m.setActive(r.active());
        m.touch();
        repository.flush();
        audit.record("UPDATE", "DEPARTMENT", id);
        return view(m);
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public void delete(UUID id) {
        var m = require(id);
        if (users.existsByDepartments_Id(id)) throw ApiException.conflict("Remove users from this department first");
        repository.delete(m);
        repository.flush();
        audit.record("DELETE", "DEPARTMENT", id);
    }

    private Department require(UUID id) {
        return repository.findById(id).orElseThrow(() -> ApiException.notFound("Department"));
    }

    private CatalogView view(Department m) {
        return new CatalogView(m.getId(), m.getCode(), m.getName(), m.getDescription(), m.isActive(), false, m.getVersion());
    }
}
