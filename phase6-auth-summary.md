# Phase 6 Summary: Authentication, jBCrypt, and Route Protection

## 1. What Was Built
* **User Model (`edu.cool.backup.model.User`)**:
  - Immutable Java 17 record: `userId`, `fullName`, `email`, `passwordHash`, `createdAt`.
  - Implements `Serializable` so it can be stored in the HTTP session safely.

* **User Data Access Object (`edu.cool.backup.dao.UserDAO`)**:
  - Implements SQL operations strictly via `PreparedStatement` to prevent SQL injection.
  - `register(fullName, email, plainPassword)`: Validates format, checks duplicate email, hashes password with `jBCrypt` (work factor 12), and inserts into `users` table.
  - `authenticate(email, plainPassword)`: Verifies credentials using `BCrypt.checkpw()`.
  - Defends against timing attacks by executing a dummy BCrypt hash verification even when an email does not exist.
  - `emailExists(email)`: Ensures emails are unique across accounts.

* **Authentication Servlets**:
  - `RegisterServlet` (`/register`): Handles registration GET (renders `register.jsp`) and POST (validates input, checks duplicate email, redirects to `/login?registered=true`).
  - `LoginServlet` (`/login`): Handles login GET (renders `login.jsp`) and POST (authenticates via `BCrypt.checkpw`, cycles session ID to prevent session fixation, binds `user` to session, redirects to `/dashboard`).
    - **Security Rule (Section 15)**: Displays generic error message *"Invalid email or password"* on failure, never leaking which part was wrong.
  - `LogoutServlet` (`/logout`): Explicitly invalidates session (`session.invalidate()`) and redirects to `/login?logged_out=true`.

* **Route Protection Filter (`edu.cool.backup.controller.AuthFilter`)**:
  - Jakarta `Filter` guarding all endpoints (`/*`).
  - Whitelists public paths: `/login`, `/register`, `/css/*`, `/js/*`, `/favicon.ico`.
  - Checks `session.getAttribute("user") != null` for all private routes (`/dashboard`, `/upload`, `/restore`, etc.). Redirects unauthenticated requests to `/login`.

* **JSP Views & CSS Styling (Section 11 Specification)**:
  - `style.css`: Minimalist design with Inter font, light theme (`#FAFBFC` background, `#FFFFFF` surface, `#2563EB` accent, `#E5E7EB` borders).
  - `login.jsp`: Centered 380px single card with clean inputs, blue focus ring, alerts for errors and logout/register notifications.
  - `register.jsp`: Centered 380px single card with validation for full name, email, password, and password confirmation.

* **Automated Verification Tests (`Phase6AuthTest.java`)**:
  - Verifies registration, password hashing, and BCrypt verification.
  - Verifies **failure paths** (Rule 7):
    - Duplicate email rejection.
    - Incorrect password rejection.
    - Non-existent user rejection.
    - Form validation rejection (short password, missing name, bad email).
  - Verifies `AuthFilter.isPublicPath()` logic.

---

## 2. Core Concepts & MERN Comparison

| Concept | MERN World (Node / Express / Mongo) | Java EE (Jakarta Servlets / Tomcat) | Plain English Explanation |
| :--- | :--- | :--- | :--- |
| **Password Hashing** | `bcrypt.hash(password, 12)` | `BCrypt.hashpw(password, BCrypt.gensalt(12))` | Never save plaintext passwords. A slow one-way mathematical hash ensures that even if database rows are dumped, passwords cannot be reversed. |
| **Session Tracking** | `express-session` with `req.session.user = user` | `request.getSession().setAttribute("user", user)` | HTTP is stateless. The server creates an in-memory session identified by a cryptographically random session ID passed in the `JSESSIONID` cookie. |
| **Route Middleware** | Express middleware: `app.use((req, res, next) => { ... })` | Jakarta `Filter` (`@WebFilter("/*")` with `chain.doFilter`) | Sits in front of servlets like an airport security checkpoint, checking if the user is authenticated before allowing the request into the core application. |
| **Session Fixation Defense** | `req.session.regenerate()` | `oldSession.invalidate(); req.getSession(true);` | Prevents attackers from stealing user sessions by forcing a new random session ID upon successful login. |

---

## 3. Acceptance Criteria & Proof
* **Criteria: User registration with BCrypt hashing and password verification**
  - **Result**: PASSED. Proved passwords hashed to `$2a$12$...` format and verified with `BCrypt.checkpw`.
* **Criteria: Duplicate-email rejection**
  - **Result**: PASSED. Attempting to register existing email throws `BackupException("An account with this email address already exists.")`.
* **Criteria: Generic login error**
  - **Result**: PASSED. Always reports `"Invalid email or password"`.
* **Criteria: Route protection (AuthFilter)**
  - **Result**: PASSED. Private routes require session; public routes whitelisted.
* **Total Project Test Suite**: **23/23 tests passed (`BUILD SUCCESS`)**.

