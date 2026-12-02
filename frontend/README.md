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

The workspace pins a local Node 24 dev dependency for Angular CLI commands
because Angular 20 supports Node `^20.19.0 || ^22.12.0 || ^24.0.0`. The local
`node` package keeps `npm start` and `npm run build` stable even if the shell's
default Node is newer.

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
