/*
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
package org.sakaiproject.e2e.tests;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.microsoft.playwright.APIResponse;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.Cookie;
import com.microsoft.playwright.options.FormData;
import com.microsoft.playwright.options.RequestOptions;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.MethodOrderer;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class LoginTest extends SakaiUiTestBase {

    private static final String USERNAME = "instructor1";

    @Test
    @Order(1)
    void isForcedToAuthWhenNoSession() {
        page.navigate("/portal/site/!admin");
        assertThat(page.locator("h2")).containsText("Log in");
    }

    @Test
    @Order(2)
    void displaysErrorsOnLogin() {
        page.navigate("/portal/");
        page.locator("input[name=\"eid\"]").fill("badusername");
        page.locator("input[name=\"pw\"]").fill("incorrect-playwright-password");
        page.locator("input[name=\"pw\"]").press("Enter");

        assertThat(page.locator("div.alert")).containsText("Invalid login");
        assertThat(page).hasURL(Pattern.compile("/portal/xlogin"));
    }

    @Test
    @Order(3)
    void redirectsToPortalOnSuccess() {
        String username = USERNAME;
        page.navigate("/portal/");
        page.locator("input[name=\"eid\"]").fill(username);
        page.locator("input[name=\"pw\"]").fill(sakai.passwordFor(username));
        page.locator("input[name=\"pw\"]").press("Enter");

        assertHome();
        assertAuthenticatedUser(username);
        List<Cookie> cookies = page.context().cookies();
        boolean hasSakaiCookie = cookies.stream().anyMatch(cookie -> "SAKAIID".equals(cookie.name));
        assertTrue(hasSakaiCookie);
    }

    @Test
    @Order(4)
    void canBypassUiAndStillLoginByRequest() {
        String username = USERNAME;
        APIResponse rejected = page.request().post("/direct/session/new",
            RequestOptions.create().setForm(FormData.create()
                .set("_username", username)
                .set("_password", "incorrect-playwright-password")));
        assertTrue(rejected.status() == 401 || rejected.status() == 403, "HTTP " + rejected.status());
        APIResponse anonymous = page.request().get("/direct/session/current.json");
        assertTrue(anonymous.ok(), "HTTP " + anonymous.status());
        JsonObject anonymousSession = JsonParser.parseString(anonymous.text()).getAsJsonObject();
        assertTrue(!anonymousSession.has("userEid") || anonymousSession.get("userEid").isJsonNull()
            || anonymousSession.get("userEid").getAsString().isBlank());

        APIResponse response = page.request().post("/direct/session/new",
            RequestOptions.create().setForm(FormData.create()
                .set("_username", username)
                .set("_password", sakai.passwordFor(username))));
        assertTrue(response.ok(), "HTTP " + response.status());
        assertAuthenticatedUser(username);
        page.navigate("/portal/");
        assertHome();
    }

    @Test
    @Order(5)
    void reusableLoginHelperCanAccessProtectedPages() {
        String username = USERNAME;
        sakai.login(username);

        assertTrue(page.navigate("/portal/site/~" + username).ok());
        assertThat(page).hasURL(Pattern.compile("/portal/site/~" + username));
        assertHome();
    }

    private void assertHome() {
        assertThat(page.getByRole(com.microsoft.playwright.options.AriaRole.LINK,
            new Page.GetByRoleOptions().setName(Pattern.compile("^Home$", Pattern.CASE_INSENSITIVE))).first()).isVisible();
    }

    private void assertAuthenticatedUser(String username) {
        APIResponse session = page.request().get("/direct/session/current.json");
        assertTrue(session.ok(), "HTTP " + session.status());
        JsonObject currentSession = JsonParser.parseString(session.text()).getAsJsonObject();
        assertEquals(username, currentSession.get("userEid").getAsString());
    }
}
