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
package org.sakaiproject.e2e.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.microsoft.playwright.APIResponse;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.sakaiproject.e2e.support.SakaiUiTestBase;

class RosterSearchTest extends SakaiUiTestBase {

    @Test
    void studentCannotDistinguishHiddenAndMissingDirectoryEntries() {
        sakai.login("student0011");
        for (String path : List.of("/direct/user/admin.json", "/direct/user/missing-" + UUID.randomUUID() + ".json")) {
            APIResponse response = page.request().get(path);
            try {
                assertEquals(404, response.status());
            } finally {
                response.dispose();
            }
        }
    }
}
