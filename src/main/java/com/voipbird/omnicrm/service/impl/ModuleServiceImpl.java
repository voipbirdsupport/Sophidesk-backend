package com.voipbird.omnicrm.service.impl;

import com.voipbird.omnicrm.dto.IdentityDtos.CatalogCreate;
import com.voipbird.omnicrm.dto.IdentityDtos.CatalogUpdate;
import com.voipbird.omnicrm.dto.IdentityDtos.CatalogView;
import com.voipbird.omnicrm.dto.PageResponse;
import com.voipbird.omnicrm.exception.ApiException;
import com.voipbird.omnicrm.model.AppModule;
import com.voipbird.omnicrm.repository.ModuleRepository;
import com.voipbird.omnicrm.repository.RoleGrantRepository;
import com.voipbird.omnicrm.service.AuditService;
import com.voipbird.omnicrm.service.ModuleService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ModuleServiceImpl implements ModuleService {
    private final ModuleRepository repository;
    private final AuditService audit;
    private final RoleGrantRepository grants;

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public CatalogView create(CatalogCreate r) {
        var m = new AppModule();
        m.setCode(r.code());
        m.setName(r.name().trim());
        m.setDescription(r.description());
        repository.saveAndFlush(m);
        audit.record("CREATE", "MODULE", m.getId());
        return view(m);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('MODULES:READ')")
    public CatalogView get(UUID id) {
        return view(require(id));
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('MODULES:READ')")
    public PageResponse<CatalogView> list(int page, int size) {
        return PageResponse.from(repository.findAll(PageRequest.of(page, size, Sort.by("code"))).map(this::view));
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public CatalogView update(UUID id, CatalogUpdate r) {
        var m = require(id);
        if (m.getVersion() != r.version()) throw ApiException.conflict("Record changed; reload before updating");
        if (m.isSystemModule() && !r.active()) throw ApiException.conflict("Built-in modules cannot be disabled");
        m.setName(r.name().trim());
        m.setDescription(r.description());
        m.setActive(r.active());
        m.touch();
        repository.flush();
        audit.record("UPDATE", "MODULE", id);
        return view(m);
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public void delete(UUID id) {
        var m = require(id);
        if (m.isSystemModule() || grants.existsByModule_Id(id))
            throw ApiException.conflict("Built-in or assigned modules cannot be deleted");
        repository.delete(m);
        repository.flush();
        audit.record("DELETE", "MODULE", id);
    }

    private AppModule require(UUID id) {
        return repository.findById(id).orElseThrow(() -> ApiException.notFound("Module"));
    }

    private CatalogView view(AppModule m) {
        return new CatalogView(m.getId(), m.getCode(), m.getName(), m.getDescription(), m.isActive(), m.isSystemModule(), m.getVersion());
    }
}
