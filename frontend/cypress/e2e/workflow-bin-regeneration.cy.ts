describe('Workflow bin regeneration', () => {
  const api = '/umls-server-rest';
  const statusPath = `${api}/workflow/bin/regenerate/jobs/test-job?projectId=5`;

  beforeEach(() => {
    cy.intercept(`${api}/**`, (request) => {
      throw new Error(`Unexpected API request: ${request.method} ${request.url}`);
    });
    cy.intercept('GET', `${api}/configure/properties`, {
      'deploy.enabled.tabs': 'workflow',
      'deploy.login.enabled': 'true',
      'deploy.license.enabled': 'false'
    });
    cy.intercept('POST', `${api}/security/user/preferences/update`, (request) => {
      request.reply(request.body);
    });
    cy.intercept('GET', `${api}/project/5`, { id: 5, name: 'QA Editing' });
    cy.intercept('POST', `${api}/project/5/users`, { users: [], totalCount: 0 });
    cy.intercept('GET', `${api}/workflow/config/all?projectId=5`, {
      configs: [{ id: 1, type: 'QUALITY_ASSURANCE', queryStyle: 'CLUSTER' }],
      totalCount: 1
    });
    cy.intercept('GET', `${api}/workflow/epoch/all?projectId=5`, { epochs: [], totalCount: 0 });
    cy.intercept('GET', `${api}/workflow/epoch?projectId=5`, { id: 1, name: '26a' });
    cy.intercept('POST', `${api}/workflow/checklist/find*`, { checklists: [], totalCount: 0 });
    cy.intercept('POST', `${api}/workflow/worklist/find*`, { worklists: [], totalCount: 0 });
    cy.intercept(
      'POST', `${api}/workflow/bin/regenerate/jobs?projectId=5&type=QUALITY_ASSURANCE`,
      { statusCode: 202, body: { id: 'test-job', state: 'QUEUED' } }
    ).as('startRegeneration');
  });

  function visitWorkflow(): void {
    cy.visit('/#/workflow', {
      onBeforeLoad(window) {
        window.localStorage.setItem('user', JSON.stringify({
          applicationRole: 'USER',
          authToken: 'TEST',
          userName: 'editor',
          projectRoleMap: { '5': 'ADMINISTRATOR' },
          userPreferences: { lastProjectId: 5, lastProjectRole: 'ADMINISTRATOR', properties: {} }
        }));
      }
    });
    cy.wait('@bins');
    cy.contains('button', 'Regenerate Bins').click();
    cy.wait('@startRegeneration');
  }

  it('refreshes QA bins when the job succeeds after a transient gateway timeout', () => {
    let polls = 0;
    cy.intercept('GET', statusPath, (request) => {
      polls += 1;
      if (polls === 2) {
        request.reply({ statusCode: 504, body: '<html>Gateway Time-out</html>' });
        return;
      }
      request.reply({ id: 'test-job', state: polls === 1 ? 'RUNNING' : 'SUCCEEDED' });
    }).as('jobStatus');
    cy.intercept('GET', `${api}/workflow/bin/all?projectId=5&type=QUALITY_ASSURANCE`, (request) => {
      request.reply({ bins: [{ id: 1, name: 'ambig_no_rel', creationTime: polls >= 3 ? 50000 : 12000 }], totalCount: 1 });
    }).as('bins');

    visitWorkflow();
    cy.wait('@jobStatus');
    cy.contains('button', 'Regenerating').should('be.disabled');
    cy.wait('@jobStatus').its('response.statusCode').should('eq', 504);
    cy.contains('Workflow bin regeneration status is unavailable.').should('not.exist');
    cy.wait(['@jobStatus', '@bins']);
    cy.contains('Workflow bins regenerated.').should('be.visible');
    cy.contains('tr', 'ambig_no_rel').should('contain.text', '50 sec');
  });

  it('reports a failed job and enables regeneration again', () => {
    cy.intercept('GET', `${api}/workflow/bin/all?projectId=5&type=QUALITY_ASSURANCE`, {
      bins: [], totalCount: 0
    }).as('bins');
    cy.intercept('GET', statusPath, { id: 'test-job', state: 'FAILED' }).as('jobStatus');

    visitWorkflow();
    cy.wait('@jobStatus');
    cy.contains('Workflow bin regeneration failed.').should('be.visible');
    cy.contains('button', 'Regenerate Bins').should('be.enabled');
  });
});
