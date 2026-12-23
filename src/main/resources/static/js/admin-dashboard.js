(() => {
    const dialog = document.getElementById('kpi-details');
    if (!dialog) return;

    const title = dialog.querySelector('#kpi-modal-title');
    const count = dialog.querySelector('#kpi-modal-count');
    const status = dialog.querySelector('#kpi-modal-status');
    const head = dialog.querySelector('#kpi-modal-head');
    const rows = dialog.querySelector('#kpi-modal-rows');
    const exportLink = dialog.querySelector('#kpi-export-link');
    const searchInput = dialog.querySelector('#kpi-modal-search');
    const fromMonthInput = dialog.querySelector('#kpi-from-month');
    const toMonthInput = dialog.querySelector('#kpi-to-month');
    const fromMonthWrap = dialog.querySelector('#kpi-from-month-wrap');
    const toMonthWrap = dialog.querySelector('#kpi-to-month-wrap');
    const pagination = dialog.querySelector('#kpi-modal-pagination');
    const pageStatus = dialog.querySelector('#kpi-page-status');
    const previousPage = dialog.querySelector('#kpi-page-previous');
    const nextPage = dialog.querySelector('#kpi-page-next');
    const pageSize = 10;
    let allRecords = [];
    let columns = [];
    let currentPage = 1;
    let requestSequence = 0;

    const readableLabel = (label) => String(label)
        .replace(/([a-z0-9])([A-Z])/g, '$1 $2')
        .replace(/[_-]+/g, ' ')
        .replace(/^\s*\w/, (letter) => letter.toUpperCase());

    const disableExport = () => {
        exportLink.removeAttribute('href');
        exportLink.classList.add('is-disabled');
        exportLink.setAttribute('aria-disabled', 'true');
    };

    const getPublicationMonthColumn = () => columns.find((column) => /publication.*month|month.*year/i.test(column));
    const normalizePublicationMonth = (value) => {
        const clean = String(value ?? '').trim();
        const iso = clean.match(/^(\d{4})-(\d{1,2})/);
        if (iso) return `${iso[1]}-${iso[2].padStart(2, '0')}`;
        const numeric = clean.match(/^(\d{1,2})[/-](\d{4})$/);
        if (numeric) return `${numeric[2]}-${numeric[1].padStart(2, '0')}`;
        const parsed = new Date(clean);
        return Number.isNaN(parsed.getTime()) ? '' : `${parsed.getFullYear()}-${String(parsed.getMonth() + 1).padStart(2, '0')}`;
    };
    const updateExportLink = () => {
        const params = new URLSearchParams({ type: dialog.dataset.kpiType || '' });
        if (searchInput.value.trim()) params.set('q', searchInput.value.trim());
        if (fromMonthInput.value) params.set('fromMonth', fromMonthInput.value);
        if (toMonthInput.value) params.set('toMonth', toMonthInput.value);
        exportLink.href = `/admin/api/kpis/export?${params.toString()}`;
    };

    const renderPage = () => {
        const query = searchInput.value.trim().toLocaleLowerCase();
        const monthColumn = getPublicationMonthColumn();
        const matches = allRecords.filter((record) => !query || columns.some((column) =>
            String(record[column] ?? '').toLocaleLowerCase().includes(query))).filter((record) => {
                const publicationMonth = monthColumn ? normalizePublicationMonth(record[monthColumn]) : '';
                return (!fromMonthInput.value || (publicationMonth && publicationMonth >= fromMonthInput.value))
                    && (!toMonthInput.value || (publicationMonth && publicationMonth <= toMonthInput.value));
            });
        const pageCount = Math.max(1, Math.ceil(matches.length / pageSize));
        currentPage = Math.min(currentPage, pageCount);
        const start = (currentPage - 1) * pageSize;
        const visible = matches.slice(start, start + pageSize);
        rows.replaceChildren();
        if (visible.length === 0) {
            const emptyRow = document.createElement('tr');
            const emptyCell = document.createElement('td');
            emptyCell.colSpan = Math.max(columns.length, 1);
            emptyCell.className = 'kpi-empty-cell';
            emptyCell.textContent = query ? 'No records match your search.' : 'There are no records in this category yet.';
            emptyRow.append(emptyCell);
            rows.append(emptyRow);
        } else {
            visible.forEach((record) => {
                const row = document.createElement('tr');
                columns.forEach((column) => {
                    const cell = document.createElement('td');
                    const value = record[column];
                    cell.textContent = value == null || String(value).trim() === '' ? '—' : String(value);
                    row.append(cell);
                });
                rows.append(row);
            });
        }
        count.textContent = query ? `${matches.length} matching record${matches.length === 1 ? '' : 's'} of ${allRecords.length}`
            : `${allRecords.length} record${allRecords.length === 1 ? '' : 's'}`;
        status.textContent = matches.length
            ? `Showing ${start + 1}-${Math.min(start + pageSize, matches.length)} of ${matches.length}${query ? ' matching' : ''} record${matches.length === 1 ? '' : 's'}`
            : (query ? 'No matching records.' : 'No records to show.');
        pagination.hidden = matches.length <= pageSize;
        pageStatus.textContent = `Page ${currentPage} of ${pageCount}`;
        previousPage.disabled = currentPage <= 1;
        nextPage.disabled = currentPage >= pageCount;
        updateExportLink();
    };

    searchInput.addEventListener('input', () => { currentPage = 1; renderPage(); });
    [fromMonthInput, toMonthInput].forEach((input) => input.addEventListener('change', () => { currentPage = 1; renderPage(); }));
    previousPage.addEventListener('click', () => { currentPage--; renderPage(); });
    nextPage.addEventListener('click', () => { currentPage++; renderPage(); });

    document.querySelectorAll('[data-kpi-type]').forEach((card) => {
        card.addEventListener('click', async () => {
            const type = card.dataset.kpiType;
            const currentRequest = ++requestSequence;
            title.textContent = card.querySelector('.dashboard-stat-label')?.textContent || 'Records';
            dialog.classList.toggle('kpi-users-view', type === 'USERS');
            count.textContent = 'Loading records...';
            status.textContent = 'Loading records...';
            searchInput.value = '';
            fromMonthInput.value = '';
            toMonthInput.value = '';
            searchInput.hidden = true;
            fromMonthWrap.hidden = true;
            toMonthWrap.hidden = true;
            dialog.dataset.kpiType = type;
            pagination.hidden = true;
            allRecords = [];
            columns = [];
            head.replaceChildren();
            rows.replaceChildren();
            disableExport();
            dialog.showModal();

            try {
                const response = await fetch(`/admin/api/kpis?type=${encodeURIComponent(type)}`, {
                    headers: { Accept: 'application/json' },
                    credentials: 'same-origin',
                    cache: 'no-store'
                });
                if (response.status === 401 || response.redirected) {
                    window.location.assign('/adminportal?sessionExpired');
                    return;
                }
                if (!response.ok) throw new Error(`Request failed (${response.status})`);
                const contentType = response.headers.get('content-type') || '';
                if (!contentType.toLocaleLowerCase().includes('application/json')) {
                    throw new Error('The server returned a page instead of records. Refresh and sign in again.');
                }
                const data = await response.json();
                if (currentRequest !== requestSequence) return;

                title.textContent = data.title || 'Records';
                allRecords = Array.isArray(data.records) ? data.records : [];
                columns = Array.isArray(data.columns) ? data.columns.filter((column) => !['record id', 'topic'].includes(String(column).trim().toLocaleLowerCase())) : [];
                currentPage = 1;
                const headerRow = document.createElement('tr');
                data.columns.forEach((column) => {
                    const cell = document.createElement('th');
                    cell.scope = 'col';
                    cell.textContent = readableLabel(column);
                    headerRow.append(cell);
                });
                head.append(headerRow);

                searchInput.hidden = false;
                const isPaperData = type === 'PAPER';
                fromMonthWrap.hidden = !isPaperData;
                toMonthWrap.hidden = !isPaperData;
                renderPage();

                updateExportLink();
                exportLink.download = `${type.toLowerCase()}-information.xlsx`;
                exportLink.classList.remove('is-disabled');
                exportLink.removeAttribute('aria-disabled');
            } catch (error) {
                if (currentRequest !== requestSequence) return;
                title.textContent = 'Could not load records';
                count.textContent = '';
                status.textContent = error.message || 'Please try again.';
            }
        });
    });

    dialog.querySelector('.admin-modal-close').addEventListener('click', () => dialog.close());
    dialog.addEventListener('click', (event) => {
        if (event.target === dialog) dialog.close();
    });
})();
