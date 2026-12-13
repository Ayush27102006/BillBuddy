# BillBuddy hosted demo

Use this copy for a separate HTTPS demo with fictional records. Keep your original Windows app and MySQL database for the viva. The hosted copy has no existing users or financial data.

## 1. Private GitHub repository

Extract the archive. Open the directory containing pom.xml and render.yaml in VS Code. Use Ctrl+Shift+P, Publish to GitHub, then choose a private repository. Keep the supplied application.properties unchanged. Never copy your local properties, database backup, or passwords here.

## 2. Separate database

At https://tidbcloud.com/ create a MySQL-compatible Starter instance within the free quota. Leave paid scaling off. Use an empty instance, never your existing local database. Open the SQL editor and run schema.sql there. Run SHOW TABLES FROM billbuddy_db and confirm nine tables. Stop if any SQL statement fails. Local MySQL and hosted TiDB are different engines, so verify the demo before relying on it.

In Connect, copy the public host, port and full username. Use a database user limited to SELECT, INSERT, UPDATE and DELETE on billbuddy_db for the app. Use the provider's password controls and keep credentials private.

## 3. Render

At https://dashboard.render.com/ choose New > Blueprint, authorize only the new private repository and select it. The included render.yaml uses Docker and the free web plan. Check pricing before applying. Render generates REMEMBER_SECRET. Enter the three private values in Render.

- DB_URL should be jdbc:mysql://HOST:PORT/billbuddy_db?sslMode=VERIFY_IDENTITY&serverTimezone=Asia/Kolkata
- DB_USERNAME is the full database username.
- DB_PASSWORD is the database password.

Replace HOST and PORT using Connect. Do not put passwords in the URL. If the service name is unavailable edit the name in render.yaml. Never paste secrets into chat or commit them to Git. No manual build or start command is needed.

## 4. Check before the viva

Open the Render HTTPS URL followed by /register.html. Create a demo account with a unique test password. Check the 12 categories, create a fictional customer and invoice, record a partial payment and refresh. Log out and back in. Verify the records and test a second account separately. The health check only checks the login page. Review logs privately if registration fails. A free service can sleep, delaying reminders and the next visit. Use localhost for your shared console demonstration.

This deployment copy removes the login hint, uses HTTPS cookies and Spring CSRF tokens, reads database settings from the environment, and uses a smaller connection pool. The schema uses utf8mb4_bin for the database default. The deployment changes require a fresh build and hosted smoke test. No public production or real financial use is intended.
