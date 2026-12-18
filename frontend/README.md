# NCI-META Angular 20 Frontend

This workspace is the NM-313 Angular 20 migration scaffold. It runs beside the
legacy AngularJS UI in `src/main/webapp`.

## Local Servers

- Legacy MEME backend and AngularJS UI: `http://localhost:8080/umls-server-rest`
- Angular 20 dev server: `http://localhost:4200`

The default Angular proxy forwards `/umls-server-rest/**` to
`http://localhost:8080`. The dev proxy forwards the same path to
`http://localhost:18080` for integration-test style backend runs.

## Commands

The workspace pins Node 24.22.1 as a local dev dependency for Angular CLI
commands. Build hosts must use Node 22.23.4 or later in the 22.x line, or
24.22.1 or later in the 24.x line. These minimum versions include the fix for
the [Node.js Brotli vulnerability, CVE-2026-111497](https://nodejs.org/en/blog/vulnerability/october-2026-security-releases).
The local `node` package keeps `npm start` and `npm run build` stable even if
the shell's default Node is newer.

```bash
npm install
npm start
npm run start:dev
npm run build
npm test
npm run e2e
```

The Cypress scripts unset `ELECTRON_RUN_AS_NODE` because Electron-based Cypress
runners fail to start when launched from shells that inherit that VS Code/Codex
environment variable.

The root `Makefile` wraps the same commands with `make frontend-*` targets.

After pulling a Node version change, run `npm install` (or `npm ci`) in this
directory to replace an existing project-local runtime. Verify it with
`./node_modules/.bin/node --version`; updating the system Node alone does not
replace this copy. Gradle's `frontendInstall` task also refreshes dependencies
when `package.json` or `package-lock.json` changes.

Node runs the frontend build, development server, and test tooling. WAR packaging
copies the compiled browser assets into `ui20/`; it does not package the Node
runtime or `node_modules`. Server remediation must also inventory system Node
installations, user/version-manager installations, build checkouts, and container
images, then restart any services still running an older runtime.

The focused edit workbench navigation regression tests use mocked API responses
and require only the frontend dev server. They cover STY and Atoms Next and
Approve/Next, filtered clusters, checklists, paging, the end of a worklist, and
approval validation that blocks navigation. They also check automatic first-concept
selection and report loading for multi-concept clusters, including page boundaries
and restoring a saved selection:

```bash
npm run e2e -- --spec cypress/e2e/edit-workbench-navigation.cy.ts --config trashAssetsBeforeRuns=false
```

Workbench navigation updates the concept and tracking record in the Angular
hash route while preserving the project, activity, worklist, and cluster filter
context. Approve/Next finds the next matching cluster before approval so it also
works when approval removes the current cluster from a status filter.

Loading a cluster selects its first listed concept and opens its report. Returning
to a saved worklist selection restores the previously selected concept instead.

The workflow bin test verifies that **Regenerate Bins** starts a background job,
keeps checking its status after a transient gateway timeout, and refreshes the
bins when the job finishes. The test uses mocked API responses.

```bash
npm run e2e -- --spec cypress/e2e/workflow-bin-regeneration.cy.ts --config trashAssetsBeforeRuns=false
```

The MEME server tracks each bulk regeneration job and its result in memory.
Starting the same regeneration while a job is queued or running returns the
active job for that project and workflow configuration.
