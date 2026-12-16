/**
 * Copyright (c) 2026 The Apereo Foundation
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


package org.sakaiproject.webapi.security;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.sakaiproject.api.app.messageforums.SynopticMsgcntrManager;
import org.sakaiproject.component.api.ServerConfigurationService;
import org.sakaiproject.exception.IdUnusedException;
import org.sakaiproject.exception.PermissionException;
import org.sakaiproject.messaging.api.UserMessagingService;
import org.sakaiproject.portal.api.PortalService;
import org.sakaiproject.site.api.SiteService;
import org.sakaiproject.tool.api.Session;
import org.sakaiproject.tool.api.SessionManager;
import org.sakaiproject.webapi.WebApiAccessConfiguration;
import org.sakaiproject.webapi.controllers.LoginController;
import org.sakaiproject.webapi.exception.GlobalExceptionHandler;
import org.sakaiproject.webapi.exception.MissingSessionException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.SpringRunner;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

@RunWith(SpringRunner.class)
@WebAppConfiguration
@ContextConfiguration(classes = WebApiAccessTest.Config.class)
public class WebApiAccessTest {

    @Configuration
    @EnableWebMvc
    @ComponentScan(basePackageClasses = LoginController.class, lazyInit = true)
    @Import({WebApiAccessConfiguration.class, WebApiAccessInterceptor.class, GlobalExceptionHandler.class})
    static class Config {
        @Bean(name = "org.sakaiproject.tool.api.SessionManager")
        SessionManager sessions() { return mock(SessionManager.class); }
        @Bean SiteService sites() { return mock(SiteService.class); }
        @Bean PortalService portal() { return mock(PortalService.class); }
        @Bean SynopticMsgcntrManager forums() { return mock(SynopticMsgcntrManager.class); }
        @Bean ServerConfigurationService configuration() { return mock(ServerConfigurationService.class); }
        @Bean UserMessagingService messaging() { return mock(UserMessagingService.class); }
    }

    @Autowired private WebApplicationContext context;
    @Autowired private RequestMappingHandlerMapping mappings;
    @Autowired private WebApiAccessInterceptor access;
    @Autowired private SessionManager sessions;
    @Autowired private SiteService sites;
    @Autowired private UserMessagingService messaging;
    @Autowired private SynopticMsgcntrManager forums;
    private MockMvc mvc;
    private Session session;

    @Before
    public void setup() {
        reset(sessions, sites, messaging, forums);
        session = mock(Session.class);
        when(sessions.getCurrentSession()).thenReturn(session);
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    public void onlyLoginAndPublicKeyAllowAnonymousRequests() {
        Set<String> allowed = Set.of("[GET] /login", "[GET] /keys/sakaipush");
        assertEquals(89, mappings.getHandlerMethods().size());
        Set<String> actual = new HashSet<>();
        mappings.getHandlerMethods().forEach((mapping, handler) -> {
            String name = mapping.getMethodsCondition() + " " + String.join(",", mapping.getPatternValues());
            MockHttpServletRequest request = new MockHttpServletRequest();
            MockHttpServletResponse response = new MockHttpServletResponse();
            if (allowed.contains(name)) {
                assertTrue(access.preHandle(request, response, handler));
                actual.add(name);
            } else {
                assertThrows(name, MissingSessionException.class, () -> access.preHandle(request, response, handler));
            }
        });
        assertEquals(allowed, actual);
        verifyNoInteractions(sites);
    }

    @Test
    public void missingSessionPreventsWrites() throws Exception {
        when(sessions.getCurrentSession()).thenReturn(null);
        mvc.perform(post("/users/me/pushEndpoint").param("endpoint", "unused")).andExpect(status().isForbidden());
        verifyNoInteractions(messaging);
    }

    @Test
    public void unavailableSessionIsForbidden() throws Exception {
        when(sessions.getCurrentSession()).thenThrow(new IllegalStateException());
        mvc.perform(get("/sites/course/forums/summary")).andExpect(status().isForbidden());
        verifyNoInteractions(sites, forums);
    }

    @Test
    public void anonymousReadDoesNotLookUpSite() throws Exception {
        mvc.perform(get("/sites/course/forums/summary")).andExpect(status().isForbidden());
        verifyNoInteractions(sites, forums);
    }

    @Test
    public void inaccessibleAndMissingSitesDoNotReachForums() throws Exception {
        when(session.getUserId()).thenReturn("member");
        when(sites.getSiteVisit("private")).thenThrow(new PermissionException("member", "site.visit", "/site/private"));
        when(sites.getSiteVisit("missing")).thenThrow(new IdUnusedException("missing"));
        mvc.perform(get("/sites/private/forums/summary")).andExpect(status().isForbidden());
        mvc.perform(get("/sites/missing/forums/summary")).andExpect(status().isNotFound());
        verifyNoInteractions(forums);
    }

    @Test
    public void authorizedMemberCanReadForums() throws Exception {
        when(session.getUserId()).thenReturn("member");
        mvc.perform(get("/sites/course/forums/summary")).andExpect(status().isOk());
        verify(sites).getSiteVisit("course");
        verify(forums).getSiteSynopticMsgcntrItems(List.of("member"), "course");
    }
}
