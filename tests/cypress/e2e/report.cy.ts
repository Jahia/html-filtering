import {createSite, createUser, deleteSite, deleteUser, grantRoles} from '@jahia/cypress';
import {
    createReportSite,
    deleteReport,
    hasStoredReport,
    getReport,
    installConfig,
    installReportAboveCap,
    installReportLimit,
    installSlowReport,
    reportConfig,
    removeGlobalCustomConfig,
    removeReportConfig,
    removeStoredReport,
    waitForRunningItems,
    removeSiteConfig,
    runReport,
    runReportAndWait,
    waitForReport
} from '../fixtures/utils';

describe('Test the HTML filtering report', () => {
    const SITE_KEY = 'testHtmlFilteringReport';
    const SITE_PATH = `/sites/${SITE_KEY}`;
    const LIST_PATH = `${SITE_PATH}/home/pagecontent`;
    const STRICT_CONFIG = reportConfig(SITE_KEY, 'strict');
    const PERMISSIVE_CONFIG = reportConfig(SITE_KEY, 'permissive');
    const USER_EDITOR = 'reportEditor';
    const USER_SERVER_ADMIN = 'reportServerAdmin';
    const USER_OTHER_ADMIN = 'reportOtherSiteAdmin';
    const OTHER_SITE = 'testHtmlFilteringReportOther';
    const PASSWORD = 'password';

    const itemsOf = report => report.items.nodes.map(item => `${item.path.replace(`${LIST_PATH}/`, '')}|${item.property}|${item.language ?? ''}|${item.markups.join(' ')}`);

    before(() => {
        removeGlobalCustomConfig();
        removeSiteConfig(SITE_KEY);
        removeReportConfig();
        deleteUser(USER_EDITOR);
        deleteUser(USER_SERVER_ADMIN);
        deleteSite(SITE_KEY);
        removeStoredReport(SITE_KEY);

        createReportSite(SITE_KEY);
        createUser(USER_EDITOR, PASSWORD);
        grantRoles(SITE_PATH, ['editor'], USER_EDITOR, 'USER');
        createUser(USER_SERVER_ADMIN, PASSWORD);
        grantRoles('/', ['server-administrator'], USER_SERVER_ADMIN, 'USER');
        deleteUser(USER_OTHER_ADMIN);
        deleteSite(OTHER_SITE);
        createSite(OTHER_SITE, {locale: 'en', languages: 'en', serverName: 'localhost', templateSet: 'html-filtering-test-module'});
        createUser(USER_OTHER_ADMIN, PASSWORD);
        grantRoles(`/sites/${OTHER_SITE}`, ['site-administrator'], USER_OTHER_ADMIN, 'USER');
    });

    after(() => {
        removeSiteConfig(SITE_KEY);
        removeReportConfig();
        deleteUser(USER_EDITOR);
        deleteUser(USER_SERVER_ADMIN);
        deleteUser(USER_OTHER_ADMIN);
        deleteSite(OTHER_SITE);
        deleteSite(SITE_KEY);
        removeStoredReport(SITE_KEY);
    });

    it('lists the properties that are not valid, one row per language', () => {
        runReportAndWait(SITE_KEY, 'EDIT').then(report => {
            expect(report.status).to.equal('DONE');
            expect(report.workspace).to.equal('EDIT');
            expect(report.finished).to.not.be.null;
            expect(itemsOf(report)).to.have.members([
                'B|textA||<script>',
                'C|textA||<img onerror>',
                'E|textI18n|fr|<script>'
            ]);
        });
    });

    it('scans the live workspace with the liveWorkspace policy', () => {
        // C is not published, and the liveWorkspace rules refuse <p>, which the editWorkspace rules allow.
        runReportAndWait(SITE_KEY, 'LIVE').then(report => {
            expect(report.workspace).to.equal('LIVE');
            expect(itemsOf(report)).to.have.members([
                'A|textA||<p>',
                'B|textA||<p> <script>',
                'E|textI18n|en|<p>',
                'E|textI18n|fr|<p> <script>'
            ]);
        });
    });

    it('pages the rows, and exports every row of every page', () => {
        runReportAndWait(SITE_KEY, 'EDIT');
        getReport(SITE_KEY, {offset: 1, limit: 1}).then(response => {
            const report = response.data.htmlFiltering.report;
            expect(report.items.totalCount).to.equal(3);
            expect(report.items.nodes).to.have.length(1);
            expect(report.csv.split('\r\n').filter(line => line.length > 0)).to.have.length(4);
        });
        getReport(SITE_KEY, {offset: 3, limit: 1}).then(response => {
            expect(response.data.htmlFiltering.report.items.nodes).to.have.length(0);
        });
    });

    it('filters the rows by path and by markup, and exports them as CSV', () => {
        runReportAndWait(SITE_KEY, 'EDIT');
        getReport(SITE_KEY, {path: `${LIST_PATH}/B`}).then(response => {
            expect(itemsOf(response.data.htmlFiltering.report)).to.deep.equal(['B|textA||<script>']);
        });
        getReport(SITE_KEY, {markup: 'onerror'}).then(response => {
            const report = response.data.htmlFiltering.report;
            expect(itemsOf(report)).to.deep.equal(['C|textA||<img onerror>']);
            expect(report.csv).to.equal(`Path,Property,Language,Markups\r\n"${LIST_PATH}/C","textA",,"<img onerror>"\r\n`);
        });
    });

    it('does not let skipOnPermissions hide content', () => {
        // The permissive edit rules refuse <p>, which the strict ones allow, so row A shows that the run read them.
        installConfig(PERMISSIVE_CONFIG);
        runReportAndWait(SITE_KEY, 'EDIT').then(report => {
            const items = itemsOf(report);
            expect(items).to.include('A|textA||<p>');
            expect(items).to.include('B|textA||<p> <script>');
            expect(items).to.include('C|textA||<img onerror>');
        });
        installConfig(STRICT_CONFIG);
    });

    it('stops at the maximum number of items', () => {
        installReportLimit();
        runReportAndWait(SITE_KEY, 'EDIT').then(report => {
            expect(report.status).to.equal('LIMIT_REACHED');
            expect(report.maxItems).to.equal(1);
            expect(report.items.totalCount).to.equal(1);
        });
        removeReportConfig();
    });

    it('stops at 2000 items when the configuration asks for more', () => {
        // The limit of 1 goes first, so a run that ignored the value above the cap would keep 1.
        installReportLimit();
        installReportAboveCap();
        runReportAndWait(SITE_KEY, 'EDIT').then(report => {
            expect(report.maxItems).to.equal(2000);
        });
        removeReportConfig();
    });

    it('runs one report at a time', () => {
        installSlowReport();
        runReport(SITE_KEY, 'EDIT').then(response => {
            expect(response.data.htmlFiltering.runReport).to.be.true;
        });
        runReport(SITE_KEY, 'LIVE').then(response => {
            expect(response.data.htmlFiltering.runReport).to.be.false;
        });
        runReport('systemsite', 'EDIT').then(response => {
            expect(response.data.htmlFiltering.runReport, 'a run on another site').to.be.false;
        });
        waitForRunningItems(SITE_KEY).then(report => {
            expect(report.status).to.equal('RUNNING');
            expect(report.itemCount).to.be.greaterThan(0);
        });
        getReport(SITE_KEY).then(response => {
            const report = response.data.htmlFiltering.report;
            expect(report.workspace).to.equal('EDIT');
        });
        waitForReport(SITE_KEY);
        removeReportConfig();
    });

    it('deletes the report of the site, and refuses it while a run of the site is pending', () => {
        installSlowReport();
        runReport(SITE_KEY, 'EDIT').then(response => {
            expect(response.data.htmlFiltering.runReport).to.be.true;
        });
        deleteReport(SITE_KEY).then(response => {
            expect(response.data.htmlFiltering.deleteReport).to.be.false;
        });
        waitForReport(SITE_KEY);
        removeReportConfig();

        deleteReport(SITE_KEY).then(response => {
            expect(response.data.htmlFiltering.deleteReport).to.be.true;
        });
        getReport(SITE_KEY).then(response => {
            expect(response.data.htmlFiltering.report).to.be.null;
        });
        hasStoredReport(SITE_KEY).should('eq', false);
    });

    it('removes the report of a deleted site at the next run', () => {
        const GONE = 'testHtmlFilteringReportGone';
        deleteSite(GONE);
        removeStoredReport(GONE);
        createSite(GONE, {locale: 'en', languages: 'en', serverName: 'localhost', templateSet: 'html-filtering-test-module'});
        runReportAndWait(GONE, 'EDIT');
        hasStoredReport(GONE).should('eq', true);
        deleteSite(GONE);

        runReportAndWait(SITE_KEY, 'EDIT');
        hasStoredReport(GONE).should('eq', false);
    });

    it('lets a server administrator read the report', () => {
        getReport(SITE_KEY, {}, {username: USER_SERVER_ADMIN, password: PASSWORD}).then(response => {
            expect(response.errors).to.be.undefined;
            expect(response.data.htmlFiltering).to.have.property('report');
        });
    });

    it('refuses the requests of the administrator of another site', () => {
        const otherAdmin = {username: USER_OTHER_ADMIN, password: PASSWORD};
        getReport(OTHER_SITE, {}, otherAdmin).then(response => {
            expect(response.errors, 'the permission on the own site').to.be.undefined;
        });
        runReport(SITE_KEY, 'EDIT', otherAdmin).then(response => {
            expect(response.errors?.[0]?.message).to.match(/permission/i);
        });
        getReport(SITE_KEY, {}, otherAdmin).then(response => {
            expect(response.errors?.[0]?.message).to.match(/permission/i);
        });
        deleteReport(SITE_KEY, otherAdmin).then(response => {
            expect(response.errors?.[0]?.message).to.match(/permission/i);
        });
    });

    it('refuses the request of a user without the permission', () => {
        const editor = {username: USER_EDITOR, password: PASSWORD};
        runReport(SITE_KEY, 'EDIT', editor).then(response => {
            expect(response.errors?.[0]?.message).to.match(/permission/i);
            expect(response.data?.htmlFiltering?.runReport).to.not.be.true;
        });
        getReport(SITE_KEY, {}, editor).then(response => {
            expect(response.errors?.[0]?.message).to.match(/permission/i);
            expect(response.data?.htmlFiltering?.report).to.not.be.ok;
        });
        deleteReport(SITE_KEY, editor).then(response => {
            expect(response.errors?.[0]?.message).to.match(/permission/i);
            expect(response.data?.htmlFiltering?.deleteReport).to.not.be.true;
        });
    });
});
