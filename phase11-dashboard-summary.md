# Phase 11: Status API & Live Dashboard Summary

## 1. Goal & Requirements
- **Goal**: Implement the user interface and polling REST API specified in Section 11 of the brief.
- **Components**:
  - `StatusApiServlet.java` (`/api/status`): Returns structured JSON containing overall metrics (total files, healthy count, provider health) and detailed backup file arrays with per-provider job statuses.
  - `StatusApiServlet.java` (`/api/retry?jobId=X`): Enables one-click manual retry of failed sync jobs from the UI.
  - `DashboardServlet.java` (`/dashboard`): Controller serving the main UI dashboard.
  - `dashboard.jsp`: Clean, modern UI with:
    - 4 metrics cards (Total files, Fully replicated files, Backblaze B2 nodes, Google Drive nodes).
    - File upload form for ad-hoc backup creation.
    - Responsive table featuring colored status badges (SUCCESS = green dot, PENDING/SYNCING = amber dot, FAILED = red dot with "Retry" action).
    - Disaster recovery audit details.
    - Primary action "Restore File" button for immediate download.
    - Automatic client-side AJAX polling every 5 seconds without page reload.

## 2. Key Java Concepts vs. MERN Analogies

| Concept | Java EE Implementation | MERN Equivalent |
| :--- | :--- | :--- |
| **REST JSON Endpoint** | `StatusApiServlet` setting `application/json` and writing escaped JSON payloads. | Express route `res.json({ totalFiles, files })`. |
| **Server-Side Rendered View** | `dashboard.jsp` populated via `req.setAttribute()` in `DashboardServlet`. | React SSR (`Next.js`) or EJS template view. |
| **Client Polling** | `setInterval(fetchStatus, 5000)` updating DOM nodes dynamically. | React `useEffect` with `setInterval` or SWR polling. |

## 3. Files Created & Modified
- [`StatusApiServlet.java`](file:///D:/Cloud%20Computing/src/main/java/edu/cool/backup/controller/StatusApiServlet.java): JSON REST API for `/api/status` and `/api/retry`.
- [`DashboardServlet.java`](file:///D:/Cloud%20Computing/src/main/java/edu/cool/backup/controller/DashboardServlet.java): Controller binding models to JSP.
- [`dashboard.jsp`](file:///D:/Cloud%20Computing/src/main/webapp/dashboard.jsp): Section 11 dashboard UI with live badges, stats, and 5s polling script.
- [`Phase11DashboardStatusTest.java`](file:///D:/Cloud%20Computing/src/test/java/edu/cool/backup/Phase11DashboardStatusTest.java): JUnit 5 test verifying JSON serialization, 401 unauthenticated guard, and retry state transition.

## 4. Test Results
- **Phase 11 Test**: 3/3 passed.

