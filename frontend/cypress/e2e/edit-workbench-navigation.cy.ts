describe('Edit workbench navigation', () => {
  const activityId = 'wrk26b_snomedct_us_default_022';
  const records = [123, 456, 789].map((id, index) => ({
    id: index + 1,
    clusterId: index + 1,
    concepts: [{ id }]
  }));

  beforeEach(() => {
    cy.clearCookies();
    cy.clearLocalStorage();
    // Keep this regression suite independent of any running backend or database.
    cy.intercept('/umls-server-rest/**', (request) => {
      throw new Error(`Unexpected API request: ${request.method} ${request.url}`);
    });
    cy.intercept('GET', '/umls-server-rest/configure/properties', {
      'deploy.enabled.tabs': 'edit',
      'deploy.login.enabled': 'true',
      'deploy.license.enabled': 'false'
    });
    cy.intercept('GET', '/umls-server-rest/project/3', {
      id: 3,
      editingEnabled: true,
      terminology: 'NCIMTH',
      version: 'latest',
      userRoleMap: { editor: 'AUTHOR' }
    });
    cy.intercept('GET', '/umls-server-rest/metadata/all/NCIMTH/latest', {
      keyValuePairLists: []
    });
    cy.intercept('GET', '/umls-server-rest/metadata/sty/NCIMTH/latest', {
      types: [{ expandedForm: 'Finding', typeId: 'T033' }]
    });
    cy.intercept('GET', /\/umls-server-rest\/content\/concept\/.+\?projectId=3$/, (request) => {
      const id = Number(new URL(request.url).pathname.split('/').pop()!.replace(/^C/, ''));
      request.reply({
        id,
        name: `Foreign body in test site ${id}`,
        terminology: 'NCIMTH',
        terminologyId: `C${id}`,
        version: 'latest',
        type: 'CONCEPT',
        lastModified: 1770000000000,
        workflowStatus: 'NEEDS_REVIEW',
        semanticTypes: [{ id: id + 1000, semanticType: 'Finding' }]
      });
    }).as('concept');
    cy.intercept('POST', '/umls-server-rest/workflow/worklist/22/records?projectId=3', {
      records,
      totalCount: records.length
    }).as('records');
    cy.intercept('POST', '/umls-server-rest/meta/concept/approve*', (request) => {
      const params = new URL(request.url).searchParams;
      expect(params.get('projectId')).to.equal('3');
      expect(params.get('activityId')).to.equal(activityId);
      expect(params.get('lastModified')).to.equal('1770000000000');
      expect(params.get('overrideWarnings')).to.equal('false');
      request.reply({ valid: true, errors: [], warnings: [] });
    }).as('approve');
  });

  function visitWorkbench(extraParams = '', workbench = 'semantic-types'): void {
    cy.visit(
      `/#/edit/${workbench}?type=CONCEPT&terminology=NCIMTH&version=latest&terminologyId=C123&componentId=123&projectId=3&recordId=1&worklistId=22&activityId=${activityId}${extraParams}`,
      {
        onBeforeLoad(window) {
          window.localStorage.setItem('user', JSON.stringify({
            applicationRole: 'USER',
            authToken: 'TEST',
            userName: 'editor',
            projectRoleMap: { '3': 'AUTHOR' },
            userPreferences: { lastProjectId: 3, lastProjectRole: 'AUTHOR', properties: {} }
          }));
        }
      }
    );
    cy.contains('.styw-concept', 'Foreign body in test site 123').should('be.visible');
    cy.contains('button', 'Approve/Next').should('not.be.disabled');
  }

  function expectConcept(id: number, recordId: number): void {
    cy.contains('.styw-concept', `Foreign body in test site ${id}`).should('be.visible');
    cy.location().should((location) => {
      const params = new URLSearchParams(location.hash.split('?')[1]);
      expect(location.search).to.equal('');
      expect(params.get('componentId')).to.equal(String(id));
      expect(params.get('recordId')).to.equal(String(recordId));
      expect(params.get('worklistId')).to.equal('22');
      expect(params.get('activityId')).to.equal(activityId);
      expect(params.has('terminologyId')).to.equal(false);
      expect(params.has('id')).to.equal(false);
    });
  }

  function visitEdit(properties: Record<string, unknown> = {}): void {
    cy.intercept('GET', '/umls-server-rest/metadata/terminology/current', {
      terminologies: [{ terminology: 'NCIMTH', version: 'latest', current: true }]
    });
    cy.intercept('GET', '/umls-server-rest/metadata/precedence/NCIMTH/latest', {
      precedence: { keyValuePairs: [] }
    });
    cy.intercept('GET', '/umls-server-rest/report/concept/*?projectId=3', (request) => {
      const id = new URL(request.url).pathname.split('/').pop();
      request.reply(`<p>Report for concept ${id}</p>`);
    }).as('report');
    cy.intercept('POST', '/umls-server-rest/workflow/worklist/available*', { totalCount: 0 });
    cy.intercept('POST', '/umls-server-rest/workflow/worklist/done*', { totalCount: 0 });
    cy.intercept('POST', '/umls-server-rest/workflow/checklist/find*', {
      checklists: [{ id: 22, name: activityId }], totalCount: 1
    });
    cy.intercept('POST', '/umls-server-rest/workflow/worklist/assigned*', {
      worklists: [{ id: 22, name: activityId }], totalCount: 1
    });
    cy.intercept('POST', '/umls-server-rest/security/user/preferences/update', (request) => {
      request.reply(request.body);
    });
    cy.visit('/#/edit', {
      onBeforeLoad(window) {
        window.localStorage.setItem('user', JSON.stringify({
          applicationRole: 'USER', authToken: 'TEST', userName: 'editor',
          projectRoleMap: { '3': 'AUTHOR' },
          userPreferences: { lastProjectId: 3, lastProjectRole: 'AUTHOR', properties }
        }));
        cy.stub(window, 'open').as('openDialog');
      }
    });
  }

  function expectSelectedConceptReport(id: number): void {
    cy.get('.concept-list-wrap tbody tr.selected').should('have.length', 1)
      .find('td').first().should('have.text', String(id));
    cy.contains('.crp-report-html', `Report for concept ${id}`).should('be.visible');
    cy.contains('button', /^Rels$/).should('not.be.disabled');
  }

  it('advances repeatedly within the STY screen and reports the end of the worklist', () => {
    visitWorkbench('&id=C123');
    cy.contains('button', /^Next$/).click();
    cy.wait('@records');
    expectConcept(456, 2);
    cy.contains('button', /^Next$/).click();
    cy.wait('@records');
    expectConcept(789, 3);

    const alert = cy.stub().as('endAlert');
    cy.on('window:alert', alert);
    cy.contains('button', /^Next$/).click();
    cy.wait('@records');
    cy.get('@endAlert').should('have.been.calledOnceWith', 'No more clusters in the worklist.');
    expectConcept(789, 3);
    cy.get('@approve.all').should('have.length', 0);
  });

  it('approves the current concept before advancing, then approves the newly loaded concept', () => {
    visitWorkbench();
    cy.contains('button', 'Approve/Next').click();
    cy.wait('@approve').its('request.url').should('include', 'conceptId=123');
    cy.wait('@records');
    expectConcept(456, 2);

    cy.contains('button', 'Approve/Next').click();
    cy.wait('@approve').its('request.url').should('include', 'conceptId=456');
    cy.wait('@records');
    expectConcept(789, 3);
  });

  it('advances through checklist records using the same hash route', () => {
    cy.intercept('POST', '/umls-server-rest/workflow/checklist/22/records?projectId=3', {
      objects: records,
      totalCount: records.length
    }).as('checklistRecords');
    visitWorkbench('&isChecklist=true');
    cy.contains('button', /^Next$/).click();
    cy.wait('@checklistRecords');
    expectConcept(456, 2);
    cy.get('@records.all').should('have.length', 0);
  });

  it('passes the active Clusters query from Edit into its dialogs', () => {
    cy.intercept('POST', '/umls-server-rest/workflow/worklist/22/records?projectId=3', (request) => {
      const matches = request.body.queryRestriction ? [records[0], records[2]] : records;
      request.reply({ records: matches, totalCount: matches.length });
    });

    visitEdit();
    cy.contains('.wl-left tr', activityId).click();
    cy.get('input[placeholder="Filter clusters…"]').type('foreign');
    cy.get('select[title="Filter by record status"]').select('N');
    cy.contains('.wl-right td', '123').click();
    cy.contains('button', /^STY$/).should('not.be.disabled').click();
    cy.contains('button', /^Atoms$/).click();
    cy.get('@openDialog').should('have.been.calledTwice').then((stub: any) => {
      for (const call of stub.getCalls()) {
        const params = new URLSearchParams(new URL(call.args[0]).hash.split('?')[1]);
        expect(params.get('recordsQuery')).to.equal('workflowStatus:N* AND foreign');
        expect(params.get('recordId')).to.equal('1');
        expect(params.get('worklistId')).to.equal('22');
      }
      return cy.visit(stub.firstCall.args[0]);
    });
    cy.contains('.styw-concept', 'Foreign body in test site 123').should('be.visible');
    cy.contains('button', 'Approve/Next').should('not.be.disabled').click();
    cy.wait('@approve');
    expectConcept(789, 3);
  });

  for (const action of ['Next', 'Approve/Next']) {
    it(`selects the first concept and report in a multi-concept cluster after ${action}`, () => {
      const clusters = [
        { id: 1, clusterId: 1, concepts: [{ id: 123 }, { id: 321 }] },
        { id: 2, clusterId: 2, concepts: [{ id: 789 }, { id: 456 }] }
      ];
      cy.intercept('POST', '/umls-server-rest/workflow/worklist/22/records?projectId=3', {
        records: clusters, totalCount: clusters.length
      });
      // The first listed concept should win even if another concept loads sooner.
      cy.intercept('GET', '/umls-server-rest/content/concept/789?projectId=3', (request) => {
        request.on('response', (response) => {
          response.setDelay(150);
        });
      });
      visitEdit();
      cy.contains('.wl-left tr', activityId).click();
      cy.contains('.wl-right td', '123').click();
      cy.contains('.concept-list-wrap tr', 'Foreign body in test site 321').should('be.visible');

      if (action === 'Next') {
        for (const id of [123, 321]) {
          cy.contains('.concept-list-wrap tr', `Foreign body in test site ${id}`).click();
          cy.contains('button', /^Approve$/).should('not.be.disabled').click();
          cy.wait('@approve').its('request.url').should('include', `conceptId=${id}`);
        }
      }
      cy.contains('button', new RegExp(`^${action}$`)).should('not.be.disabled').click();
      cy.get('.concept-list-wrap tbody tr').first().find('td').first().should('have.text', '789');
      expectSelectedConceptReport(789);
      cy.get('@approve.all').should('have.length', 2);
      cy.contains('.concept-list-wrap tr', 'Foreign body in test site 456').click();
      expectSelectedConceptReport(456);
    });
  }

  for (const mode of ['Assigned', 'Checklists']) {
    it(`selects the first concept after Next crosses a ${mode === 'Assigned' ? 'worklist' : 'checklist'} page`, () => {
      const firstPage = Array.from({ length: 10 }, (_, index) => ({
        id: index + 1, clusterId: index + 1,
        concepts: index === 9 ? [{ id: 123 }, { id: 321 }] : [{ id: 1000 + index }]
      }));
      const nextCluster = { id: 11, clusterId: 11, concepts: [{ id: 789 }, { id: 456 }] };
      cy.intercept('POST', /\/umls-server-rest\/workflow\/(worklist|checklist)\/22\/records\?projectId=3$/, (request) => {
        const matches = request.body.startIndex === 0 ? firstPage : [nextCluster];
        request.reply({ records: matches, totalCount: 11 });
      }).as('clusterPage');
      visitEdit({
        worklistModeTab: mode, editWorklist: 22, editRecord: 10, editConcept: 321,
        editRecordPaging: JSON.stringify({ page: 1, pageSize: 10 })
      });
      // Returning to a worklist must still restore a previously selected non-first concept.
      expectSelectedConceptReport(321);
      cy.wait('@clusterPage').its('request.body.startIndex').should('equal', 0);
      cy.contains('button', /^Next$/).click();
      cy.wait('@clusterPage').its('request.body.startIndex').should('equal', 10);
      expectSelectedConceptReport(789);
      cy.get('.wl-right .selected-row').first().find('td').first().should('have.text', '11');
    });
  }

  for (const workbench of ['semantic-types', 'atoms']) {
    for (const action of ['Next', 'Approve/Next']) {
      it(`keeps ${workbench} ${action} within the filtered clusters`, () => {
        const filtered = [records[0], records[2]];
        cy.intercept('POST', '/umls-server-rest/workflow/worklist/22/records?projectId=3', (request) => {
          expect(request.body.queryRestriction).to.equal('foreign');
          expect(request.body.sortField).to.equal('clusterId');
          expect(request.body.ascending).to.equal(true);
          request.reply({ records: filtered, totalCount: filtered.length });
        }).as('filteredRecords');

        visitWorkbench('&recordsQuery=foreign', workbench);
        cy.contains('button', new RegExp(`^${action}$`)).click();
        cy.wait('@filteredRecords');
        if (action === 'Approve/Next') cy.wait('@approve');
        expectConcept(789, 3);
        cy.location('hash').should('include', 'recordsQuery=foreign');

        const alert = cy.stub().as('filteredEnd');
        cy.on('window:alert', alert);
        cy.contains('button', /^Next$/).click();
        cy.wait('@filteredRecords');
        cy.get('@filteredEnd').should('have.been.calledOnceWith', 'No more clusters in the worklist.');
        expectConcept(789, 3);
      });
    }
  }

  it('preserves a checklist text and status filter when approval removes the current match', () => {
    const query = 'workflowStatus:N* AND foreign';
    let approved = false;
    cy.intercept('POST', '/umls-server-rest/workflow/checklist/22/records?projectId=3', (request) => {
      expect(request.body.queryRestriction).to.equal(query);
      const filtered = approved ? [records[2]] : [records[0], records[2]];
      request.reply({ objects: filtered, totalCount: filtered.length });
    }).as('filteredChecklist');
    cy.intercept('POST', '/umls-server-rest/meta/concept/approve*', (request) => {
      approved = true;
      request.reply({ valid: true, errors: [], warnings: [] });
    }).as('filteredApproval');

    visitWorkbench(`&isChecklist=true&recordsQuery=${encodeURIComponent(query)}`);
    cy.contains('button', 'Approve/Next').click();
    cy.wait('@filteredApproval');
    expectConcept(789, 3);
    cy.location().should((location) => {
      const params = new URLSearchParams(location.hash.split('?')[1]);
      expect(params.get('recordsQuery')).to.equal(query);
      expect(params.get('isChecklist')).to.equal('true');
    });
    cy.get('@records.all').should('have.length', 0);
  });

  it('continues across response pages without dropping the cluster filter', () => {
    cy.intercept('POST', '/umls-server-rest/workflow/worklist/22/records?projectId=3', (request) => {
      expect(request.body.queryRestriction).to.equal('foreign');
      // Short pages exercise finding the current record on a later page, then crossing a boundary.
      const pages = [[{ id: 90, clusterId: 0 }], [records[0]], [records[2]]];
      request.reply({ records: pages[request.body.startIndex], totalCount: 3 });
    }).as('pagedMatches');

    visitWorkbench('&recordsQuery=foreign');
    cy.contains('button', /^Next$/).click();
    cy.wait('@pagedMatches').its('request.body.startIndex').should('equal', 0);
    cy.wait('@pagedMatches').its('request.body.startIndex').should('equal', 1);
    cy.wait('@pagedMatches').its('request.body.startIndex').should('equal', 2);
    expectConcept(789, 3);
  });

  for (const validation of [
    { valid: false, errors: ['Approval blocked.'], warnings: [] },
    { valid: true, errors: [], warnings: ['Approval needs review.'] }
  ]) {
    it(`stays on the current concept when approval returns ${validation.errors.length ? 'errors' : 'warnings'}`, () => {
      cy.intercept('POST', '/umls-server-rest/meta/concept/approve*', validation).as('blockedApproval');
      const alert = cy.stub().as('validationAlert');
      cy.on('window:alert', alert);
      visitWorkbench();
      cy.contains('button', 'Approve/Next').click();
      cy.wait('@blockedApproval');
      cy.get('@validationAlert').should('have.been.calledOnce');
      cy.contains('.styw-concept', 'Foreign body in test site 123').should('be.visible');
      cy.location('hash').should('include', 'recordId=1');
      cy.get('@records.all').should('have.length', 1);
    });
  }
});
