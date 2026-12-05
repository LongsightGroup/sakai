/**
 * Copyright (c) 2003-2026 The Apereo Foundation
 *
 * Licensed under the Educational Community License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *             http://opensource.org/licenses/ecl2
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.sakaiproject.entitybroker.providers;

import java.util.List;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;
import org.sakaiproject.component.api.ServerConfigurationService;
import org.sakaiproject.entitybroker.DeveloperHelperService;
import org.sakaiproject.entitybroker.EntityReference;
import org.sakaiproject.entitybroker.entityprovider.search.Search;
import org.sakaiproject.entitybroker.exception.EntityNotFoundException;
import org.sakaiproject.entitybroker.providers.model.EntityUser;
import org.sakaiproject.user.api.User;
import org.sakaiproject.user.api.UserDirectoryService;
import org.sakaiproject.util.BaseResourceProperties;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * Test user visibility restrictions in {@link UserEntityProvider} (SAK-53210).
 */
@RunWith(MockitoJUnitRunner.Silent.class)
public class UserEntityProviderRestrictedViewTest {

    private UserEntityProvider provider;

    @Mock
    private DeveloperHelperService developerHelperService;
    @Mock
    private ServerConfigurationService serverConfigurationService;
    @Mock
    private UserDirectoryService userDirectoryService;
    @Mock
    private User user;
    @Mock
    private User admin;

    @Before
    public void setUp() throws Exception {
        provider = new UserEntityProvider();
        provider.setDeveloperHelperService(developerHelperService);
        provider.setServerConfigurationService(serverConfigurationService);
        provider.setUserDirectoryService(userDirectoryService);

        when(user.getId()).thenReturn("1");
        when(user.getEid()).thenReturn("user1");
        when(user.getReference()).thenReturn("/user/1");
        when(user.getProperties()).thenReturn(new BaseResourceProperties());
        when(user.getCreatedBy()).thenReturn(admin);
        when(user.getModifiedBy()).thenReturn(admin);

        when(admin.getId()).thenReturn("admin");
        when(admin.getEid()).thenReturn("admin");
        when(admin.getEmail()).thenReturn("admin@example.edu");
        when(admin.getReference()).thenReturn("/user/admin");
        when(admin.getProperties()).thenReturn(new BaseResourceProperties());
        when(admin.getCreatedBy()).thenReturn(admin);
        when(admin.getModifiedBy()).thenReturn(admin);

        when(userDirectoryService.getUser("1")).thenReturn(user);
        when(userDirectoryService.getUser("admin")).thenReturn(admin);
        when(userDirectoryService.getUsers(1, 50)).thenReturn(List.of(admin));
        when(serverConfigurationService.getInt("entity.users.maxlimit", 50)).thenReturn(50);
    }

    @Test
    public void testGetEntityInternal() {
        EntityReference ref = new EntityReference("/user/1");

        when(developerHelperService.getConfigurationSetting("entity.users.viewall", false)).thenReturn(false);
        when(developerHelperService.isEntityRequestInternal("/user/1")).thenReturn(true);
        when(developerHelperService.getCurrentUserId()).thenReturn("admin");

        Object entity = provider.getEntity(ref);
        assertNotNull(entity);
        assertTrue(entity instanceof EntityUser);
        assertEquals("/user/admin", ((EntityUser) entity).getOwner());
    }

    @Test
    public void testGetEntityAdmin() {
        EntityReference ref = new EntityReference("/user/1");

        when(developerHelperService.getConfigurationSetting("entity.users.viewall", false)).thenReturn(false);
        when(developerHelperService.isEntityRequestInternal("/user/1")).thenReturn(false);
        when(developerHelperService.getCurrentUserReference()).thenReturn("/user/admin");
        when(developerHelperService.getCurrentUserId()).thenReturn("admin");
        when(developerHelperService.isUserAllowedInEntityReference(eq("/user/admin"), eq(UserDirectoryService.SECURE_VIEW_USER_ANY), any())).thenReturn(true);

        Object entity = provider.getEntity(ref);
        assertNotNull(entity);
        assertTrue(entity instanceof EntityUser);
        assertEquals("/user/admin", ((EntityUser) entity).getOwner());
    }

    @Test
    public void testGetEntityViewAllSignedInOnly() {
        EntityReference ref = new EntityReference("/user/admin");

        when(developerHelperService.getConfigurationSetting("entity.users.viewall", false)).thenReturn(true);
        when(developerHelperService.getCurrentUserId()).thenReturn("1");

        Object entity = provider.getEntity(ref);
        assertNotNull(entity);
        assertTrue(entity instanceof EntityUser);

        when(developerHelperService.getCurrentUserId()).thenReturn(null);
        assertThrows(EntityNotFoundException.class, () -> provider.getEntity(ref));
    }

    @Test
    public void testGetEntitySelf() {
        EntityReference ref = new EntityReference("/user/1");

        when(developerHelperService.getConfigurationSetting("entity.users.viewall", false)).thenReturn(false);
        when(developerHelperService.isEntityRequestInternal("/user/1")).thenReturn(false);
        when(developerHelperService.getCurrentUserId()).thenReturn("1");

        Object entity = provider.getEntity(ref);
        assertNotNull(entity);
        assertTrue(entity instanceof EntityUser);
        assertEquals("/user/admin", ((EntityUser) entity).getOwner());
    }

    @Test
    public void testGetEntityDeniedTreatedAsNotFound() {
        EntityReference ref = new EntityReference("/user/admin");

        when(developerHelperService.getConfigurationSetting("entity.users.viewall", false)).thenReturn(false);
        when(developerHelperService.isEntityRequestInternal("/user/admin")).thenReturn(false);
        when(developerHelperService.getCurrentUserReference()).thenReturn("/user/1");
        when(developerHelperService.getCurrentUserId()).thenReturn("1");

        assertThrows(EntityNotFoundException.class, () -> provider.getEntity(ref));
        assertFalse(provider.entityExists("admin"));
    }

    @Test
    public void testGetEntitiesFiltersInaccessibleUsers() {
        EntityReference ref = new EntityReference("/user");

        when(developerHelperService.getConfigurationSetting("entity.users.viewall", false)).thenReturn(false);
        when(developerHelperService.getCurrentUserReference()).thenReturn("/user/1");
        when(developerHelperService.getCurrentUserId()).thenReturn("1");

        List<?> results = provider.getEntities(ref, new Search());
        assertTrue(results.isEmpty());
    }
}
