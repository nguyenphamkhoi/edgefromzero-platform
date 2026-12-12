package com.edgefromzero.forum.category.api;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.web.ClientIpResolver;
import com.edgefromzero.forum.category.application.AdminCategoryView;
import com.edgefromzero.forum.category.application.CategoryView;
import com.edgefromzero.forum.category.application.ManageCategories;
import com.edgefromzero.forum.category.application.StaffActor;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * FRM-01: the public Category list and the Administrators' Category management. {@code CATEGORY_MANAGE} is checked on
 * the application methods; the account is read from {@code Authentication}, so the generated operations carry no
 * {@code jwt} parameter.
 */
@RestController
class CategoryController {

    private static final String ADMIN = "/api/v1/admin/forum/categories";

    private final ManageCategories categories;
    private final ClientIpResolver clientIps;

    CategoryController(ManageCategories categories, ClientIpResolver clientIps) {
        this.categories = categories;
        this.clientIps = clientIps;
    }

    @GetMapping("/api/v1/public/forum/categories")
    List<CategoryView> listPublicCategories() {
        return categories.listPublicCategories();
    }

    @GetMapping(ADMIN)
    List<AdminCategoryView> listAdminCategories(HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return categories.listAdminCategories();
    }

    @PostMapping(ADMIN)
    @ResponseStatus(HttpStatus.CREATED)
    AdminCategoryView createCategory(
            Authentication authentication, @Valid @RequestBody CreateCategoryRequest request, HttpServletRequest http) {
        return categories.createCategory(actor(authentication, http), request.slug(), request.toCommand());
    }

    @PutMapping(ADMIN + "/{id}")
    AdminCategoryView updateCategory(
            Authentication authentication,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateCategoryRequest request,
            HttpServletRequest http) {
        return categories.updateCategory(actor(authentication, http), id, request.version(), request.toCommand());
    }

    @DeleteMapping(ADMIN + "/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteCategory(Authentication authentication, @PathVariable UUID id, HttpServletRequest http) {
        categories.deleteCategory(actor(authentication, http), id);
    }

    private StaffActor actor(Authentication authentication, HttpServletRequest http) {
        try {
            return new StaffActor(UUID.fromString(authentication.getName()), clientIps.resolve(http));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new BusinessException(CommonErrorCode.UNAUTHENTICATED, "Sign in to continue.");
        }
    }
}
