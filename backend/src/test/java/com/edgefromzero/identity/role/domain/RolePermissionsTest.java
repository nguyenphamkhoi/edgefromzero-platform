package com.edgefromzero.identity.role.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.edgefromzero.identity.account.domain.Role;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RolePermissionsTest {

    private static final Set<Permission> MEMBER = EnumSet.of(Permission.FORUM_PARTICIPATE, Permission.JOURNAL_USE);

    @Test
    void of_member_holdsOnlyTheTwoMemberPermissions() {
        assertThat(RolePermissions.of(Role.MEMBER)).isEqualTo(MEMBER);
    }

    @Test
    void of_moderator_holdsTheModerationPermissions() {
        assertThat(RolePermissions.of(Role.MODERATOR))
                .containsExactlyInAnyOrder(
                        Permission.USER_MUTE,
                        Permission.SANCTION_VIEW,
                        Permission.MODERATION_QUEUE,
                        Permission.FORUM_MODERATE,
                        Permission.REPORT_READ,
                        Permission.DASHBOARD_VIEW);
    }

    @Test
    void of_author_holdsThePostPermissions() {
        assertThat(RolePermissions.of(Role.AUTHOR))
                .containsExactlyInAnyOrder(
                        Permission.POST_WRITE,
                        Permission.POST_SUBMIT,
                        Permission.POST_IMAGE_UPLOAD,
                        Permission.DASHBOARD_VIEW);
    }

    @Test
    void of_admin_holdsEveryStaffPermissionAndNoMemberPermission() {
        var staff = EnumSet.allOf(Permission.class);
        staff.removeAll(MEMBER);
        assertThat(RolePermissions.of(Role.ADMIN)).isEqualTo(staff);
    }

    @Test
    void of_adminOnlyPermissions_belongToAdminAlone() {
        for (var permission : List.of(
                Permission.USER_MANAGE,
                Permission.USER_BAN,
                Permission.ROLE_ASSIGN,
                Permission.AUDIT_READ,
                Permission.POST_PUBLISH,
                Permission.SITE_SETTINGS,
                Permission.NEWSLETTER_SEND,
                Permission.REDIRECT_MANAGE,
                Permission.TEMPLATE_EDIT,
                Permission.EMAIL_HEALTH,
                Permission.CATEGORY_MANAGE)) {
            for (var role : List.of(Role.MEMBER, Role.MODERATOR, Role.AUTHOR)) {
                assertThat(RolePermissions.of(role)).doesNotContain(permission);
            }
            assertThat(RolePermissions.of(Role.ADMIN)).contains(permission);
        }
    }

    @Test
    void dashboardView_isHeldByAuthorModeratorAndAdminButNotMember() {
        for (var role : List.of(Role.AUTHOR, Role.MODERATOR, Role.ADMIN)) {
            assertThat(RolePermissions.of(role)).contains(Permission.DASHBOARD_VIEW);
        }
        assertThat(RolePermissions.of(Role.MEMBER)).doesNotContain(Permission.DASHBOARD_VIEW);
    }

    @Test
    void permissionsFor_authorWithMfa_getsDashboardViewButNotCategoryManage() {
        assertThat(RolePermissions.permissionsFor(Set.of(Role.MEMBER, Role.AUTHOR), true, true))
                .contains(Permission.DASHBOARD_VIEW, Permission.POST_WRITE)
                .doesNotContain(Permission.CATEGORY_MANAGE);
        assertThat(RolePermissions.permissionsFor(Set.of(Role.MEMBER, Role.AUTHOR), true, false))
                .doesNotContain(Permission.DASHBOARD_VIEW);
    }

    @Test
    void isStaff_isTrueForEveryPermissionExceptTheTwoMemberOnes() {
        for (var permission : Permission.values()) {
            assertThat(permission.isStaff()).isEqualTo(!MEMBER.contains(permission));
        }
    }

    @Test
    void permissionsFor_memberWithVerifiedEmail_getsTheMemberPermissions() {
        assertThat(RolePermissions.permissionsFor(Set.of(Role.MEMBER), true, false))
                .isEqualTo(MEMBER);
    }

    @Test
    void permissionsFor_memberWithUnverifiedEmail_getsNothing() {
        assertThat(RolePermissions.permissionsFor(Set.of(Role.MEMBER), false, false))
                .isEmpty();
    }

    @Test
    void permissionsFor_memberWithMfaButUnverifiedEmail_stillGetsNothing() {
        assertThat(RolePermissions.permissionsFor(Set.of(Role.MEMBER), false, true))
                .isEmpty();
    }

    @Test
    void permissionsFor_adminWithoutMfa_getsNoStaffPermission() {
        assertThat(RolePermissions.permissionsFor(Set.of(Role.MEMBER, Role.ADMIN), true, false))
                .isEqualTo(MEMBER);
    }

    @Test
    void permissionsFor_adminWithMfaAndVerifiedEmail_getsEveryPermission() {
        assertThat(RolePermissions.permissionsFor(Set.of(Role.MEMBER, Role.ADMIN), true, true))
                .isEqualTo(EnumSet.allOf(Permission.class));
    }

    @Test
    void permissionsFor_moderatorWithMfaAndUnverifiedEmail_getsStaffPermissionsOnly() {
        assertThat(RolePermissions.permissionsFor(Set.of(Role.MEMBER, Role.MODERATOR), false, true))
                .isEqualTo(RolePermissions.of(Role.MODERATOR));
    }

    @Test
    void permissionsFor_combinedRoles_unionTheirPermissions() {
        assertThat(RolePermissions.permissionsFor(Set.of(Role.MODERATOR, Role.AUTHOR), true, true))
                .contains(Permission.FORUM_MODERATE, Permission.POST_WRITE)
                .doesNotContain(Permission.POST_PUBLISH);
    }

    @Test
    void permissionNames_areSorted() {
        assertThat(RolePermissions.permissionNames(Set.of(Role.MEMBER), true, false))
                .containsExactly("FORUM_PARTICIPATE", "JOURNAL_USE");
    }

    @Test
    void holdsStaffRole_isTrueOnlyWithAStaffRole() {
        assertThat(RolePermissions.holdsStaffRole(Set.of(Role.MEMBER))).isFalse();
        assertThat(RolePermissions.holdsStaffRole(Set.of(Role.MEMBER, Role.AUTHOR)))
                .isTrue();
    }

    @Test
    void parse_addsMemberAndRefusesUnknownRoles() {
        assertThat(RoleSet.parse(List.of("MODERATOR"))).contains(EnumSet.of(Role.MEMBER, Role.MODERATOR));
        assertThat(RoleSet.parse(List.of())).contains(EnumSet.of(Role.MEMBER));
        assertThat(RoleSet.parse(List.of("ROOT"))).isEmpty();
        assertThat(RoleSet.parse(List.of("admin"))).isEmpty();
    }
}
