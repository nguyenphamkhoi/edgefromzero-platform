package com.edgefromzero.forum.category.application;

import com.edgefromzero.common.error.BusinessException;
import com.edgefromzero.common.error.CommonErrorCode;
import com.edgefromzero.common.event.AuditEntry;
import com.edgefromzero.common.event.AuditRecorder;
import com.edgefromzero.common.id.Ids;
import com.edgefromzero.forum.ForumModuleConfig;
import com.edgefromzero.forum.category.domain.Category;
import com.edgefromzero.forum.category.domain.CategoryDetails;
import com.edgefromzero.forum.category.domain.CategoryRejectedException;
import com.edgefromzero.forum.category.domain.CategorySlug;
import com.edgefromzero.forum.category.domain.SystemCategoryProtectedException;
import com.edgefromzero.identity.facade.MemberDirectory;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FRM-01: every visitor lists the forum's Categories; an Administrator ({@code CATEGORY_MANAGE}, which needs
 * {@code mfa: true}) creates, edits and deletes them. Each change writes its audit entry ({@code category.created},
 * {@code category.updated}, {@code category.deleted}) through the forum outbox in the same transaction. No event.
 */
@Service
public class ManageCategories {

    static final String TARGET = "category";
    static final String CREATED = "category.created";
    static final String UPDATED = "category.updated";
    static final String DELETED = "category.deleted";

    private final CategoryStore categories;
    private final MemberDirectory members;
    private final AuditRecorder audit;
    private final Clock clock;

    public ManageCategories(CategoryStore categories, MemberDirectory members, AuditRecorder audit, Clock clock) {
        this.categories = categories;
        this.members = members;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * The public list by position, then name, each Category with the count of its visible Threads and the most recently
     * active one (FRM-03): two queries for the whole list.
     */
    @Transactional(readOnly = true)
    public List<CategoryView> listPublicCategories() {
        var activity = categories.activity();
        return categories.findAll().stream()
                .map(category -> publicView(category, activity.get(category.id())))
                .toList();
    }

    @PreAuthorize("hasAuthority('CATEGORY_MANAGE')")
    @Transactional(readOnly = true)
    public List<AdminCategoryView> listAdminCategories() {
        var activity = categories.activity();
        return categories.findAll().stream()
                .map(category -> adminView(category, activity.get(category.id())))
                .toList();
    }

    /** A new Category; its Slug is fixed from now on. A taken Slug is {@code 409 CATEGORY_SLUG_TAKEN}. */
    @PreAuthorize("hasAuthority('CATEGORY_MANAGE')")
    @Transactional
    public AdminCategoryView createCategory(StaffActor actor, String slug, CategoryCommand command) {
        var now = clock.instant();
        Category category;
        try {
            category = Category.create(Ids.newId(), CategorySlug.of(slug), details(command), now);
        } catch (CategoryRejectedException rejected) {
            throw invalid(rejected);
        }
        if (categories.slugTaken(category.slug())) {
            throw slugTaken();
        }
        try {
            categories.insert(category, actor.id().toString());
        } catch (CategorySlugTakenException taken) {
            throw slugTaken();
        }
        record(actor, CREATED, category.id(), null, category.auditFields(), now);
        return adminView(category);
    }

    /**
     * Replaces the editable fields when {@code version} is the stored one (else {@code 409 CONFLICT}). A System category
     * keeps who may start Threads and its Q&amp;A mode ({@code 409 CATEGORY_SYSTEM_PROTECTED}). An edit that changes
     * nothing writes nothing and records no audit entry.
     */
    @PreAuthorize("hasAuthority('CATEGORY_MANAGE')")
    @Transactional
    public AdminCategoryView updateCategory(StaffActor actor, UUID id, long version, CategoryCommand command) {
        var category = found(id);
        CategoryDetails next;
        try {
            next = details(command);
        } catch (CategoryRejectedException rejected) {
            throw invalid(rejected);
        }
        if (category.version() != version) {
            throw versionConflict();
        }
        var now = clock.instant();
        Category.Changes changes;
        try {
            changes = category.edit(next, now);
        } catch (SystemCategoryProtectedException protectedCategory) {
            throw systemProtected(protectedCategory);
        }
        if (changes.none()) {
            return adminView(category, categories.activity().get(id));
        }
        if (!categories.update(category, version, actor.id().toString())) {
            throw versionConflict();
        }
        category.stored();
        record(actor, UPDATED, id, changes.before(), changes.after(), now);
        return adminView(category, categories.activity().get(id));
    }

    /**
     * Deletes a Category; a System category is {@code 409 CATEGORY_SYSTEM_PROTECTED}, one that holds Threads (of any
     * status) {@code 409 CATEGORY_NOT_EMPTY}.
     */
    @PreAuthorize("hasAuthority('CATEGORY_MANAGE')")
    @Transactional
    public void deleteCategory(StaffActor actor, UUID id) {
        var category = found(id);
        try {
            category.checkDeletable();
        } catch (SystemCategoryProtectedException protectedCategory) {
            throw systemProtected(protectedCategory);
        }
        if (categories.hasThreads(id)) {
            throw notEmpty();
        }
        try {
            if (!categories.delete(id)) {
                throw notFound();
            }
        } catch (CategoryNotEmptyException threadStarted) {
            throw notEmpty();
        }
        record(actor, DELETED, id, category.auditFields(), null, clock.instant());
    }

    private Category found(UUID id) {
        return categories.findById(id).orElseThrow(ManageCategories::notFound);
    }

    private void record(
            StaffActor actor,
            String action,
            UUID id,
            Map<String, Object> before,
            Map<String, Object> after,
            Instant at) {
        audit.record(
                ForumModuleConfig.SCHEMA,
                new AuditEntry(
                        actor.id(), label(actor.id()), action, TARGET, id.toString(), actor.ip(), before, after, at));
    }

    /** The actor's handle through the identity facade; the account id when the account is gone. */
    private String label(UUID actorId) {
        var member = members.find(Set.of(actorId)).get(actorId);
        return member == null ? actorId.toString() : member.handle();
    }

    private static CategoryDetails details(CategoryCommand command) {
        return CategoryDetails.of(
                command.name(),
                command.description(),
                command.position(),
                command.colour(),
                command.whoCanStart(),
                command.qaMode());
    }

    static CategoryView publicView(Category category, CategoryStore.Activity activity) {
        var details = category.details();
        return new CategoryView(
                category.id(),
                category.slug(),
                details.name(),
                details.description(),
                details.colour(),
                details.whoCanStart(),
                details.qaMode(),
                category.system(),
                activity == null ? 0 : activity.threadCount(),
                activity == null ? null : activity.latest());
    }

    static AdminCategoryView adminView(Category category) {
        return adminView(category, null);
    }

    static AdminCategoryView adminView(Category category, CategoryStore.Activity activity) {
        var details = category.details();
        return new AdminCategoryView(
                category.id(),
                category.slug(),
                details.name(),
                details.description(),
                details.colour(),
                details.whoCanStart(),
                details.qaMode(),
                category.system(),
                activity == null ? 0 : activity.threadCount(),
                activity == null ? null : activity.latest(),
                details.position(),
                category.version());
    }

    private static BusinessException invalid(CategoryRejectedException rejected) {
        return new BusinessException(CommonErrorCode.VALIDATION_FAILED, rejected.getMessage());
    }

    private static BusinessException notFound() {
        return new BusinessException(CategoryErrorCode.CATEGORY_NOT_FOUND, "Category not found.");
    }

    private static BusinessException notEmpty() {
        return new BusinessException(
                CategoryErrorCode.CATEGORY_NOT_EMPTY, "The category holds threads; move or delete them first.");
    }

    private static BusinessException slugTaken() {
        return new BusinessException(CategoryErrorCode.CATEGORY_SLUG_TAKEN, "Another category holds this slug.");
    }

    private static BusinessException systemProtected(SystemCategoryProtectedException cause) {
        return new BusinessException(CategoryErrorCode.CATEGORY_SYSTEM_PROTECTED, cause.getMessage());
    }

    private static BusinessException versionConflict() {
        return new BusinessException(
                CommonErrorCode.CONFLICT, "The category changed since you opened it; reload it and edit again.");
    }
}
