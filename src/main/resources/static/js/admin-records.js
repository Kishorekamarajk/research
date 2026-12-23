(() => {
    document.querySelectorAll('.paper-field-edit-toggle').forEach((button) => {
        button.addEventListener('click', () => {
            const row = button.closest('.paper-field-row');
            const form = row?.querySelector('.paper-field-edit-form');
            if (!form) return;
            form.hidden = !form.hidden;
            button.setAttribute('aria-expanded', String(!form.hidden));
            if (!form.hidden) form.querySelector('[name="label"]')?.focus();
        });
    });
    document.querySelectorAll('.paper-field-edit-cancel').forEach((button) => {
        button.addEventListener('click', () => {
            const row = button.closest('.paper-field-row');
            const form = row?.querySelector('.paper-field-edit-form');
            const toggle = row?.querySelector('.paper-field-edit-toggle');
            if (!form || !toggle) return;
            form.reset();
            form.hidden = true;
            toggle.setAttribute('aria-expanded', 'false');
            toggle.focus();
        });
    });
    document.querySelectorAll('[data-paper-field-type]').forEach((select) => {
        const form = select.form;
        const options = form?.querySelector('.paper-field-options');
        const updateOptionsVisibility = () => {
            if (options) options.hidden = select.value !== 'SELECT';
        };
        select.addEventListener('change', updateOptionsVisibility);
        updateOptionsVisibility();
    });

    const importForm = document.getElementById('admin-excel-import-form');
    const importFile = document.getElementById('admin-excel-import-file');
    const importDialog = document.getElementById('admin-import-summary');
    let importedRecordCount = 0;
    if (importForm && importFile && importDialog) {
        const closeImportDialog = () => {
            importDialog.close();
            if (importedRecordCount > 0) window.location.reload();
        };
        const showImportSummary = (summary) => {
            summary = summary && typeof summary === 'object' ? summary : {};
            const skipped = summary.skippedRows || {};
            const warnings = Array.isArray(skipped) ? skipped
                : Array.isArray(skipped.details) ? skipped.details
                    : Array.isArray(skipped.rows) ? skipped.rows : [];
            importedRecordCount = (summary.linkedToRegisteredUsers || 0) + (summary.pendingUserRegistration || 0)
                + (summary.importedWithoutSubmitterEmail || 0);
            document.getElementById('admin-import-summary-title').textContent = importedRecordCount > 0 ? 'Import summary' : 'Import needs attention';
            document.getElementById('import-total-rows').textContent = summary.totalRows ?? 0;
            document.getElementById('import-linked-count').textContent = summary.linkedToRegisteredUsers ?? 0;
            document.getElementById('import-pending-count').textContent = summary.pendingUserRegistration ?? 0;
            document.getElementById('import-no-email-count').textContent = summary.importedWithoutSubmitterEmail ?? 0;
            const skippedCount = Number.isFinite(Number(skipped.count)) ? Number(skipped.count) : warnings.length;
            document.getElementById('import-skipped-count').textContent = skippedCount;
            const message = document.getElementById('admin-import-message');
            const suppliedMessage = summary.message || summary.error || summary.detail;
            message.textContent = suppliedMessage || (importedRecordCount === 0 && skippedCount === 0
                ? 'No records were imported. Check that this page matches the worksheet type and that the workbook contains data rows.' : '');
            message.hidden = !message.textContent;
            const warningsSection = document.getElementById('admin-import-warnings-section');
            const warningList = document.getElementById('admin-import-warning-list');
            warningList.replaceChildren();
            warnings.forEach((warning) => {
                const item = document.createElement('li');
                item.textContent = warning.rowNumber > 0 ? `Row ${warning.rowNumber}: ${warning.reason}` : warning.reason;
                warningList.append(item);
            });
            if (warnings.length === 0 && skippedCount > 0 && suppliedMessage) {
                const item = document.createElement('li');
                item.textContent = suppliedMessage;
                warningList.append(item);
            }
            warningsSection.hidden = warningList.children.length === 0;
            importDialog.showModal();
        };
        importFile.addEventListener('change', async () => {
            const file = importFile.files?.[0];
            if (!file) return;
            if (!file.name.toLowerCase().endsWith('.xlsx') || file.size === 0 || file.size > 1024 * 1024) {
                const reason = !file.name.toLowerCase().endsWith('.xlsx') ? 'Choose a file with the .xlsx extension.'
                    : file.size === 0 ? 'The selected workbook is empty.' : 'The workbook exceeds the 1 MB upload limit.';
                showImportSummary({ totalRows: 0, linkedToRegisteredUsers: 0, pendingUserRegistration: 0,
                    skippedRows: { count: 1, details: [{ rowNumber: 0, reason }] } });
                importFile.value = '';
                return;
            }
            const type = document.querySelector('.dashboard-topbar-title')?.textContent?.toLowerCase().includes('patent') ? 'patent' : 'paper';
            const button = importForm.querySelector('.admin-import-button');
            const csrfToken = importForm.querySelector('[name="_csrf"]')?.value;
            if (button) button.textContent = 'Importing…';
            try {
                const response = await fetch(`/admin/api/submissions/import?type=${type}`, {
                    method: 'POST', body: new FormData(importForm),
                    headers: { Accept: 'application/json', ...(csrfToken ? { 'X-CSRF-TOKEN': csrfToken } : {}) },
                    credentials: 'same-origin'
                });
                const responseText = await response.text();
                let summary;
                try { summary = JSON.parse(responseText); }
                catch { summary = { error: responseText.trim() || `The import request failed (HTTP ${response.status}).` }; }
                if (response.status === 404) {
                    summary.error = 'Import endpoint not found (HTTP 404). Restart the Spring Boot app from this project so the admin import route is loaded.';
                } else if (response.status === 403) {
                    summary.error = 'Import was denied (HTTP 403). Sign in to the Admin page again, refresh it, then retry the upload.';
                } else if (!response.ok && !summary.error && !summary.message && !summary.detail) {
                    summary.error = `The import request failed (HTTP ${response.status}).`;
                }
                showImportSummary(summary);
            } catch {
                showImportSummary({ totalRows: 0, linkedToRegisteredUsers: 0, pendingUserRegistration: 0,
                    skippedRows: { count: 1, details: [{ rowNumber: 0, reason: 'The server could not be reached. Please try again.' }] } });
            } finally {
                importFile.value = '';
                if (button) button.textContent = '↑     (.xlsx)';
            }
        });
        importDialog.querySelector('.admin-modal-close')?.addEventListener('click', closeImportDialog);
        document.getElementById('admin-import-done')?.addEventListener('click', closeImportDialog);
        importDialog.addEventListener('click', (event) => { if (event.target === importDialog) closeImportDialog(); });
    }

    const dialog = document.getElementById('submission-details');
    if (!dialog) return;

    const rows = dialog.querySelector('#details-modal-fields');
    const title = dialog.querySelector('#details-modal-title');
    const submitter = dialog.querySelector('#details-modal-submitter');
    const closeButton = dialog.querySelector('.admin-modal-close');

    const readableLabel = (key) => String(key)
        .replace(/([a-z0-9])([A-Z])/g, '$1 $2')
        .replace(/[_-]+/g, ' ')
        .replace(/^\s*\w/, (letter) => letter.toUpperCase());

    document.querySelectorAll('.admin-view-fields').forEach((button) => {
        button.addEventListener('click', () => {
            let fields;
            try {
                fields = JSON.parse(button.dataset.fields || '{}');
            } catch {
                fields = { 'Submitted details': button.dataset.fields || '' };
            }

            title.textContent = button.dataset.title || 'Research submission';
            submitter.textContent = button.dataset.submitter || '';
            rows.replaceChildren();

            const canonicalField = (key) => {
                const normalized = String(key).toLocaleLowerCase().replace(/[^a-z0-9]/g, '');
                if (['title', 'papertitle', 'patenttitle'].includes(normalized)) return 'recordtitle';
                if (['papername', 'venue', 'conferencename', 'journalname'].includes(normalized)) return 'papername';
                if (['publication', 'publicationname'].includes(normalized)) return 'publicationname';
                if (['publicationyear', 'publicationmonth', 'publicationmonthandyear', 'monthyearconference'].includes(normalized)) return 'publicationperiod';
                if (['paperbelongstodomains', 'researchdomains'].includes(normalized)) return 'researchdomains';
                if (['otherauthor', 'otherauthors'].includes(normalized)) return 'otherauthors';
                if (['inventor', 'inventors'].includes(normalized)) return 'inventors';
                if (['patentfilingcountry', 'country'].includes(normalized)) return 'patentfilingcountry';
                return normalized;
            };
            const uniqueFields = new Map();
            Object.entries(fields).forEach(([key, value]) => {
                if (value == null || String(value).trim() === '') return false;
                const canonical = canonicalField(key);
                const existing = uniqueFields.get(canonical);
                if (!existing || (canonical === 'publicationperiod' && String(value).trim().length > String(existing.value).trim().length)) {
                    uniqueFields.set(canonical, { key, value });
                }
            });
            const entries = [...uniqueFields.values()].map(({ key, value }) => [
                canonicalField(key) === 'publicationperiod' ? 'Publication month and year' : key, value
            ]);
            if (!entries.length) entries.push(['Submission data', 'No additional fields.']);

            entries.forEach(([key, value]) => {
                const row = document.createElement('tr');
                const labelCell = document.createElement('th');
                const valueCell = document.createElement('td');
                labelCell.scope = 'row';
                labelCell.textContent = readableLabel(key);
                valueCell.textContent = value == null || String(value).trim() === '' ? '—' : String(value);
                row.append(labelCell, valueCell);
                rows.append(row);
            });

            dialog.showModal();
        });
    });

    closeButton.addEventListener('click', () => dialog.close());
    dialog.addEventListener('click', (event) => {
        if (event.target === dialog) dialog.close();
    });
})();
