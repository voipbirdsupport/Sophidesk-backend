package com.voipbird.omnicrm.service;
import com.voipbird.omnicrm.dto.IdentityDtos.*;
import com.voipbird.omnicrm.dto.PageResponse;
import java.util.UUID;
public interface DepartmentService {CatalogView create(CatalogCreate r);CatalogView get(UUID id);PageResponse<CatalogView> list(int page,int size);CatalogView update(UUID id,CatalogUpdate r);void delete(UUID id);}
