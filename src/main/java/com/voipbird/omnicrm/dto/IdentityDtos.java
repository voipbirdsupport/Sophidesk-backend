package com.voipbird.omnicrm.dto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.*;
public final class IdentityDtos {
    private IdentityDtos(){}
    public record CatalogCreate(@NotBlank @Pattern(regexp="[A-Z][A-Z0-9_]{1,49}") String code,@NotBlank @Size(max=100) String name,@Size(max=500) String description){}
    public record CatalogUpdate(@NotBlank @Size(max=100) String name,@Size(max=500) String description,@NotNull Boolean active,@NotNull @PositiveOrZero Long version){}
    public record CatalogView(UUID id,String code,String name,String description,boolean active,boolean systemModule,long version){}
    public record GrantRequest(@NotNull UUID moduleId,boolean read,boolean create,boolean update,boolean delete){}
    public record GrantView(UUID moduleId,String moduleCode,boolean read,boolean create,boolean update,boolean delete){}
    public record RoleCreate(@NotBlank @Pattern(regexp="[A-Z][A-Z0-9_]{1,49}") String code,@NotBlank @Size(max=100) String name,@Size(max=500) String description,@NotNull @Size(max=100) List<@NotNull @Valid GrantRequest> grants){}
    public record RoleUpdate(@NotBlank @Size(max=100) String name,@Size(max=500) String description,@NotNull Boolean active,@NotNull @Size(max=100) List<@NotNull @Valid GrantRequest> grants,@NotNull @PositiveOrZero Long version){}
    public record RoleView(UUID id,String code,String name,String description,boolean active,List<GrantView> grants,long version){}
    public record UserCreate(@NotBlank @Pattern(regexp="[a-zA-Z0-9][a-zA-Z0-9._-]{2,79}") String username,@NotBlank @Email @Size(max=254) String email,@NotBlank @Size(max=150) String displayName,@NotBlank @Size(min=12,max=72) String password,@Pattern(regexp="[0-9]{3,8}") String extension,@Size(max=60) String phone,@NotNull @Size(max=50) Set<@NotNull UUID> roleIds,@NotNull @Size(max=100) Set<@NotNull UUID> departmentIds){@Override public String toString(){return "UserCreate[redacted]";}}
    public record UserUpdate(@NotBlank @Email @Size(max=254) String email,@NotBlank @Size(max=150) String displayName,@Pattern(regexp="[0-9]{3,8}") String extension,@Size(max=60) String phone,@NotNull Boolean active,@NotNull @Size(max=50) Set<@NotNull UUID> roleIds,@NotNull @Size(max=100) Set<@NotNull UUID> departmentIds,@NotNull @PositiveOrZero Long version){}
    public record UserView(UUID id,String username,String email,String displayName,String extension,String phone,boolean active,boolean systemAdmin,Set<UUID> roleIds,Set<UUID> departmentIds,Instant createdAt,long version){
        public UserView(UUID id,String username,String email,String displayName,String extension,boolean active,
                        boolean systemAdmin,Set<UUID> roleIds,Set<UUID> departmentIds,Instant createdAt,long version) {
            this(id,username,email,displayName,extension,null,active,systemAdmin,roleIds,departmentIds,createdAt,version);
        }
    }
    public record UserRoleUpdate(@NotNull @Size(max=50) Set<@NotNull UUID> roleIds, Boolean systemAdmin,
                                 @NotNull @PositiveOrZero Long version) {}
    public record PasswordReset(@NotBlank @Size(min=12,max=72) String password){@Override public String toString(){return "PasswordReset[redacted]";}}
}
