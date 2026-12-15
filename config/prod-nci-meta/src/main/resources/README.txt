NCI-META RESOURCE NOTES

This directory is no longer a packaged `config.properties` deployment source.
Runtime settings now come from:

- `src/main/resources/application.properties`
- environment variables supplied by systemd, Gradle, or a shell setup script

The remaining files in this directory are retained for narrower operational
purposes:

- `images/**` and `app/page/general/**` are used as deploy-specific web
  resource overlays by the Gradle `prepareWebapp` task.
- `migrate-table-generators.sql` and `validate-table-generators.sql` are
  operational database migration/validation helpers.
- `META/MRCOLS.RRF` and `META/MRFILES.RRF` support NCI-META metadata workflows.
- `bin/**` and `crontab.txt` are operational scripts. NM-310 modernizes the
  retained production scripts to inherit common runtime values from the
  production `setenv.sh` while keeping script-specific settings local.
  `load.csh` was retired because the old Maven load flow is now covered by
  Gradle admin tasks.

The old Maven assembly descriptor for creating a `term-server-config-prod-nci-meta`
zip has been removed. Do not add a new `config.properties` here; add new runtime
configuration defaults to `src/main/resources/application.properties` instead.

SPRING BOOT DEPLOYMENT NOTES

NCI-META production now runs as a Spring Boot executable WAR with embedded
Tomcat. Do not deploy the WAR under the old external Tomcat `webapps` directory.
The external `tomcat-evs-meme` service should be stopped/disabled so the Boot
service can own port 8080.

Build the executable WAR from the checked-out branch:

```
./gradlew clean bootWar
```

Install the built artifact outside the old Tomcat tree:

```
mkdir -p /local/content/MEME/MEME5/ncim/deploy
cp build/libs/ROOT-2.0.0-SNAPSHOT-webapp.war \
  /local/content/MEME/MEME5/ncim/deploy/nci-meme5-webapp.war
```

The `nci-meme5` systemd service should source the server-owned production
environment file before starting Java:

```
/local/content/MEME/MEME5/ncim/setenv.sh
```

That file should contain only production overrides, such as:

- `APP_DIR`
- `DATA_DIR`
- `INDEX_DIR`
- `SOURCE_DATA_DIR`
- `DB_HOST`
- `DB_PORT`
- `DB_NAME`
- `DB_USER`
- `DB_PASSWORD`
- `DB_ALLOWED_HOSTS`
- `SERVER_PORT=8080`
- `SERVER_SERVLET_CONTEXT_PATH=/ncim-server-rest`
- `BASE_URL`
- `REST_CLIENT_ALLOWED_HOSTS`
- `COMPUTE_PREFERRED_NAME_HANDLERS=DEFAULT`
- `APP_SERVICE=nci-meme5`
- `DEPLOY_*`
- `MAIL_*`
- `SECURITY_*`

Keep COMPUTE_PREFERRED_NAME_HANDLERS=DEFAULT for NCI MEME insertions, including
SNOMEDCT_US. This preserves the RrfComputePreferredNameHandler selection from
the old NCI production configuration. The RF2 handler expects native RF2
description types and camel-case acceptabilityId attributes; MEME subset
insertions preserve uppercase ACCEPTABILITYID instead. Native RF2 deployments
can opt into DEFAULT,SNOMEDCT,SNOMEDCT_US, but this is not the NCI MEME setting.
Restart the application after changing handler configuration because handlers
are cached at initialization. Existing builds can use the JVM override
-Dcompute.preferred.name.handler=DEFAULT before -jar to restore NCI selection.

Expected service command:

```
/bin/bash -lc 'source /local/content/MEME/MEME5/ncim/setenv.sh && exec java -Dcatalina.base=/local/content/MEME/MEME5/ncim -jar /local/content/MEME/MEME5/ncim/deploy/nci-meme5-webapp.war'
```

The `catalina.base` value is retained for legacy Log4j paths, especially
`logs/user_activity.log`. Ensure this directory exists and is writable by the
service user:

```
/local/content/MEME/MEME5/ncim/logs
```

Main console output should be captured by systemd or redirected to an app log,
for example:

```
/local/content/MEME/MEME5/ncim/logs/nci-meme5.out
```

Server Restart process steps depend on systemd restarting the executable WAR
after an intentional clean application exit. The `nci-meme5` unit must retain a
restart policy such as:

```
Restart=always
RestartSec=10
```

When a `SERVERRESTART` step runs, MEME records the pending process execution,
exits the Spring Boot application, and resumes the same process automatically
after systemd starts the service again.

If a file is used for stdout/stderr, configure log rotation for it. The public
URL should continue routing through the existing proxy:

```
https://meme-edit.semantics.cancer.gov/ncim-server-rest
  -> http://ncias-q3793-c.nci.nih.gov:8080/ncim-server-rest
```

The web overlay from this directory is applied during `./gradlew war`,
`./gradlew bootWar`, and `./gradlew explodeWar`.

Operational scripts under `bin/` should use the same production environment
file. The retained csh scripts self-bootstrap through bash when `APP_DIR` is
missing because `setenv.sh` uses bash syntax that tcsh cannot source directly.

For a manual nightly run, use:

```
/bin/tcsh -f /local/content/MEME/MEME5/ncim/bin/nightlyTasks.csh
```

The scripts use `$SETENV` when it is set, or
`/local/content/MEME/MEME5/ncim/setenv.sh` otherwise.

`nightlyTasks.csh` starts the Daily Editing Report in the background, then polls
the `process_executions` row until the report reaches a terminal state. It only
continues to workflow-bin regeneration and service restart after the report
finishes successfully.

The Thursday Daily Editing Report is followed by a Weekly Editing Report in the
same process execution, using the existing report recipients. The weekly tally
covers Friday through Thursday in the daily report's timezone (UTC on MEME-EDIT).
It includes records at the opening Friday midnight and stops just before the
following Friday midnight. Nightly maintenance waits for both reports.
