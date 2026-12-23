document.addEventListener('DOMContentLoaded', () => {
    const yearSelect = document.getElementById('analytics-year');
    const bars = document.getElementById('publication-bars');
    const labels = document.getElementById('publication-month-labels');
    const axis = document.getElementById('publication-axis');
    const ranking = document.getElementById('author-ranking');
    if (!yearSelect || !bars || !labels || !axis || !ranking) return;

    const text = (id, value) => { const element = document.getElementById(id); if (element) element.textContent = value; };
    const svg = (tag, attrs) => {
        const element = document.createElementNS('http://www.w3.org/2000/svg', tag);
        Object.entries(attrs).forEach(([key, value]) => element.setAttribute(key, value));
        return element;
    };
    try {
        const data = JSON.parse(document.getElementById('admin-analytics-data')?.dataset.analytics || '{}');
        const totalPaperRecords = Number(data.totalPapers || 0);
        const monthly = new Map((data.monthlyPublications || []).map((item) => [item.month, Number(item.count) || 0]));
        const monthlyPatents = new Map((data.monthlyPatents || []).map((item) => [item.month, Number(item.count) || 0]));
        const monthlyCategoryCounts = data.monthlyCategoryCounts || [];
        const paperCategories = data.paperCategories || [];
        const categoryKpiGrid = document.getElementById('category-kpi-grid');
        const monthlyDomainCounts = data.monthlyDomainCounts || [];
        const domainKpiGrid = document.getElementById('domain-kpi-grid');
        const domainKpiToggle = document.getElementById('domain-kpi-toggle');
        const totalPatentRecords = Number(data.totalPatents || 0);
        const years = Array.from({ length: 8 }, (_, index) => String(2023 + index));
        const currentYear = String(data.currentYear || new Date().getFullYear());
        yearSelect.replaceChildren(...years.map((year) => {
            const option = document.createElement('option'); option.value = year; option.textContent = year; return option;
        }));
        yearSelect.value = years.includes(currentYear) ? currentYear : '2023';

        const updateYearKpi = (year) => {
            const yearCount = [...monthly.entries()].reduce((sum, [month, count]) => month.startsWith(`${year}-`) ? sum + count : sum, 0);
            const patentYearCount = [...monthlyPatents.entries()].reduce((sum, [month, count]) => month.startsWith(`${year}-`) ? sum + count : sum, 0);
            text('analytics-patents-year', patentYearCount.toLocaleString());
            text('analytics-patents-caption', `Filing month recorded in ${year}`);
            text('analytics-this-year', yearCount.toLocaleString());
            text('analytics-current-year', `Publication month recorded in ${year}`);
            text('category-kpi-year', `Publication year: ${year}`);
            if (categoryKpiGrid) {
                const counts = new Map();
                monthlyCategoryCounts.forEach((row) => {
                    if (String(row.month).startsWith(`${year}-`)) {
                        const category = String(row.category);
                        counts.set(category, (counts.get(category) || 0) + (Number(row.count) || 0));
                    }
                });
                categoryKpiGrid.replaceChildren(...paperCategories.map((category) => {
                    const card = document.createElement('article');
                    card.className = 'category-kpi-card';
                    const label = document.createElement('span');
                    label.className = 'category-kpi-label';
                    label.textContent = category;
                    const count = document.createElement('strong');
                    count.textContent = (counts.get(category) || 0).toLocaleString();
                    const caption = document.createElement('small');
                    caption.textContent = 'papers';
                    card.append(label, count, caption);
                    return card;
                }));
            }
            text('domain-kpi-year', `Publication year: ${year}`);
            if (domainKpiGrid) {
                const counts = new Map();
                monthlyDomainCounts.forEach((row) => {
                    if (String(row.month).startsWith(`${year}-`)) {
                        const domain = String(row.domain);
                        counts.set(domain, (counts.get(domain) || 0) + (Number(row.count) || 0));
                    }
                });
                const domains = [...new Set([...(data.researchDomains || []), ...counts.keys()])];
                const renderDomainCards = () => {
                    const expanded = domainKpiToggle?.getAttribute('aria-expanded') === 'true';
                    domainKpiGrid.classList.toggle('domain-kpi-collapsed', !expanded);
                    domainKpiGrid.replaceChildren(...domains.map((domain, index) => {
                    const card = document.createElement('article');
                    card.className = 'category-kpi-card';
                    if (!expanded && index >= 5) card.hidden = true;
                    const label = document.createElement('span');
                    label.className = 'category-kpi-label';
                    label.textContent = domain;
                    const count = document.createElement('strong');
                    count.textContent = (counts.get(domain) || 0).toLocaleString();
                    const caption = document.createElement('small');
                    caption.textContent = 'papers';
                    card.append(label, count, caption);
                    return card;
                    }));
                    if (domainKpiToggle) {
                        domainKpiToggle.hidden = domains.length <= 5;
                        domainKpiToggle.textContent = expanded ? 'Show less' : 'View all';
                        domainKpiToggle.setAttribute('aria-expanded', String(expanded));
                    }
                };
                renderDomainCards();
                if (domainKpiToggle && !domainKpiToggle.dataset.bound) {
                    domainKpiToggle.addEventListener('click', () => {
                        domainKpiToggle.setAttribute('aria-expanded', String(domainKpiToggle.getAttribute('aria-expanded') !== 'true'));
                        renderDomainCards();
                    });
                    domainKpiToggle.dataset.bound = 'true';
                }
            }
        };
        updateYearKpi(yearSelect.value);
        const authors = data.topAuthors || [];
        if (authors.length) {
            text('analytics-top-author', authors[0].name);
            text('analytics-top-author-count', `${authors[0].count} ${Number(authors[0].count) === 1 ? 'paper' : 'papers'} credited`);
            ranking.replaceChildren();
            const max = Math.max(1, ...authors.map((author) => Number(author.count) || 0));
            authors.forEach((author, index) => {
                const row = document.createElement('div'); row.className = 'author-ranking-row';
                const head = document.createElement('div'); head.className = 'author-ranking-head';
                const name = document.createElement('span'); name.className = 'author-ranking-name'; name.textContent = author.name;
                const count = document.createElement('strong'); count.textContent = author.count;
                head.append(name, count);
                const track = document.createElement('div'); track.className = 'author-ranking-track';
                const fill = document.createElement('span'); fill.style.width = `${Math.max(4, Number(author.count) / max * 100)}%`; fill.classList.toggle('ranking-second', index === 1); track.append(fill);
                row.append(head, track); ranking.append(row);
            });
        } else {
            text('analytics-top-author', totalPaperRecords ? 'No author details' : 'No records yet');
            text('analytics-top-author-count', totalPaperRecords ? 'Add First author or Other authors values to paper records' : 'Import a workbook from Admin → Paper information');
            ranking.replaceChildren();
            const emptyAuthors = document.createElement('p');
            emptyAuthors.className = 'analytics-empty';
            emptyAuthors.textContent = totalPaperRecords
                ? 'Paper records exist, but their author fields are empty.'
                : 'No paper records found. Import your Excel workbook from Admin → Paper information → Import Excel.';
            ranking.append(emptyAuthors);
        }

        const drawMonthly = (year) => {
            bars.replaceChildren(); labels.replaceChildren(); axis.replaceChildren();
            const values = Array.from({ length: 12 }, (_, index) => {
                const monthNumber = String(index + 1).padStart(2, '0');
                if (year !== 'all') return monthly.get(`${year}-${monthNumber}`) || 0;
                return [...monthly.entries()].reduce((sum, [month, count]) => sum + (month.endsWith(`-${monthNumber}`) ? count : 0), 0);
            });
            const max = Math.max(1, ...values);
            const axisValues = [max, Math.ceil(max * 2 / 3), Math.ceil(max / 3), 0];
            axisValues.forEach((value, index) => {
                const label = svg('text', { x: 4, y: [29, 89, 149, 209][index] }); label.textContent = value; axis.append(label);
            });
            const slot = 706 / 12;
            values.forEach((value, index) => {
                const x = 42 + slot * index + slot * .23;
                const height = value / max * 164;
                if (value) bars.append(svg('rect', { x, y: 205 - height, width: slot * .54, height, rx: 5, class: 'publication-bar' }));
                const center = 42 + slot * index + slot / 2;
                const countLabel = svg('text', { x: center, y: Math.max(29, 205 - height - 9), 'text-anchor': 'middle', style: 'font-size:11px;font-weight:700;fill:#476382' });
                countLabel.textContent = value;
                bars.append(countLabel);
                const label = svg('text', { x: center, y: 235, 'text-anchor': 'middle' });
                label.textContent = new Date(2000, index, 1).toLocaleString('en', { month: 'short' }); labels.append(label);
            });
            document.getElementById('publication-chart')?.classList.toggle('has-publications', values.some(Boolean));
            const empty = document.querySelector('#publication-chart .analytics-empty');
            if (empty) empty.hidden = values.some(Boolean);
            const publicationTotal = values.reduce((sum, value) => sum + value, 0);
            const periodLabel = year === 'all' ? 'across all years' : `in ${year}`;
            text('publication-chart-caption', totalPaperRecords
                ? `${publicationTotal} published ${publicationTotal === 1 ? 'paper' : 'papers'} ${periodLabel}, grouped by publication month.`
                : 'No paper records are saved in the connected database. Import the Excel workbook to populate this chart.');
            const emptyMessage = document.querySelector('#publication-chart .analytics-empty');
            if (emptyMessage && !totalPaperRecords) emptyMessage.textContent = 'No paper records found. Import your workbook under Admin → Paper information.';
        };
        const drawPatentMonthly = (year) => {
            const patentBars = document.getElementById('patent-bars');
            const patentLabels = document.getElementById('patent-month-labels');
            const patentAxis = document.getElementById('patent-axis');
            if (!patentBars || !patentLabels || !patentAxis) return;
            patentBars.replaceChildren(); patentLabels.replaceChildren(); patentAxis.replaceChildren();
            const values = Array.from({ length: 12 }, (_, index) => {
                const monthNumber = String(index + 1).padStart(2, '0');
                if (year !== 'all') return monthlyPatents.get(`${year}-${monthNumber}`) || 0;
                return [...monthlyPatents.entries()].reduce((sum, [month, count]) => sum + (month.endsWith(`-${monthNumber}`) ? count : 0), 0);
            });
            const max = Math.max(1, ...values);
            [max, Math.ceil(max * 2 / 3), Math.ceil(max / 3), 0].forEach((value, index) => {
                const label = svg('text', { x: 4, y: [29, 89, 149, 209][index] });
                label.textContent = value;
                patentAxis.append(label);
            });
            const slot = 706 / 12;
            values.forEach((value, index) => {
                const x = 42 + slot * index + slot * .23;
                const height = value / max * 164;
                if (value) patentBars.append(svg('rect', { x, y: 205 - height, width: slot * .54, height, rx: 5, class: 'patent-bar' }));
                const center = 42 + slot * index + slot / 2;
                const countLabel = svg('text', { x: center, y: Math.max(29, 205 - height - 9), 'text-anchor': 'middle', style: 'font-size:11px;font-weight:700;fill:#476382' });
                countLabel.textContent = value;
                patentBars.append(countLabel);
                const label = svg('text', { x: center, y: 235, 'text-anchor': 'middle' });
                label.textContent = new Date(2000, index, 1).toLocaleString('en', { month: 'short' });
                patentLabels.append(label);
            });
            document.getElementById('patent-chart')?.classList.toggle('has-publications', values.some(Boolean));
            const empty = document.querySelector('#patent-chart .analytics-empty');
            if (empty) empty.hidden = values.some(Boolean);
            const total = values.reduce((sum, value) => sum + value, 0);
            const period = year === 'all' ? 'across all years' : `in ${year}`;
            text('patent-chart-caption', totalPatentRecords
                ? `${total} filed ${total === 1 ? 'patent' : 'patents'} ${period}, grouped by filing month.`
                : 'No patent records are saved in the connected database.');
        };
        yearSelect.addEventListener('change', () => {
            drawMonthly(yearSelect.value);
            drawPatentMonthly(yearSelect.value);
            updateYearKpi(yearSelect.value);
        });
        drawMonthly(yearSelect.value);
        drawPatentMonthly(yearSelect.value);
    } catch (error) {
        text('publication-chart-caption', 'Could not load research analytics. Refresh the page to try again.');
        ranking.replaceChildren();
        const message = document.createElement('p'); message.className = 'analytics-empty'; message.textContent = 'Analytics are temporarily unavailable.'; ranking.append(message);
    }
});
