# Sakai 23.x Playwright smoke tests

Run against a disposable English-language Sakai 23.x instance with demo users
enabled, the tutorial disabled and the SAKAIID cookie. Use JDK 11. Set the base
URL to the same origin as Sakai's serverUrl.

```sh
export PLAYWRIGHT_BASE_URL=http://localhost:8080
mvn -Pe2e -pl e2e-tests test
```

Set `PLAYWRIGHT_HEADLESS=false` to watch Chromium. Use `-Dtest=LoginTest` to run
only the login and session checks. The roster test checks directory privacy
with a demo student. No course or group setup is required.

GitHub Actions builds Sakai, starts Tomcat and runs these checks on pushes
and pull requests to `23.x-hardened`. On failure it uploads the test reports,
screenshots, Playwright traces and Tomcat logs. Treat these as sensitive because
traces can include session cookies and form values.
