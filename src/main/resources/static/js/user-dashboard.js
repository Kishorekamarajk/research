document.addEventListener('DOMContentLoaded', () => {
    const entries = [...document.querySelectorAll('.dashboard-recent-row')];
    const now = new Date();
    const paperCount = entries.filter((entry) => entry.dataset.type === 'PAPER').length;
    const patentCount = entries.length - paperCount;
    const total = entries.length;
    const donut = document.getElementById('portfolio-donut');
    if (donut) {
        const paperShare = total ? paperCount / total * 100 : 0;
        donut.style.background = total
            ? `conic-gradient(#4285d4 0 ${paperShare}%, #22a9a1 ${paperShare}% 100%)`
            : '#e8eef5';
    }

    const monthKey = (date) => `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}`;
    const entryMonth = (entry) => {
        const submittedMonth = entry.dataset.date?.slice(0, 7);
        if (entry.dataset.type !== 'PAPER') return submittedMonth;
        try {
            const details = JSON.parse(entry.dataset.details || '{}');
            const rawMonth = details.publicationMonth || details.publicationYear
                || details['Publication month and year'] || details['Publication year']
                || details['Month & Year (Conference)'];
            if (!rawMonth) return submittedMonth;
            const value = String(rawMonth).trim();
            const iso = value.match(/^(\d{4})-(\d{1,2})/);
            if (iso) return `${iso[1]}-${iso[2].padStart(2, '0')}`;
            const yearOnly = value.match(/^(\d{4})$/);
            if (yearOnly) return `${yearOnly[1]}-01`;
            const date = new Date(value.replace(/\s*\([^)]*\)/g, '').replace(/[.]+$/, ''));
            if (!Number.isNaN(date.getTime())) return monthKey(date);
        } catch (error) {
            // Malformed historical fields fall back to the submission date.
        }
        return submittedMonth;
    };
    entries.forEach((entry) => {
        const date = entry.querySelector('time');
        const month = entryMonth(entry);
        if (date && month) {
            date.textContent = month;
            date.dateTime = `${month}-01`;
        }
    });
    const yearSelect = document.getElementById('chart-year-select');
    const submissionYears = entries
        .map((entry) => Number(entryMonth(entry)?.slice(0, 4)))
        .filter((year) => Number.isFinite(year) && year >= 1900 && year <= 2100);
    const currentYear = now.getFullYear();
    const minYear = Math.min(2023, ...submissionYears);
    const maxYear = Math.max(currentYear + 1, 2030, ...submissionYears);
    const availableYears = [];
    for (let year = maxYear; year >= minYear; year--) availableYears.push(year);
    if (yearSelect) {
        yearSelect.replaceChildren(...availableYears.map((year) => new Option(String(year), String(year))));
        yearSelect.value = String(currentYear);
    }

    const drawChart = (selectedYear) => {
        const barGroup = document.getElementById('chart-bars');
        const labelGroup = document.getElementById('chart-labels');
        const chart = document.getElementById('activity-chart');
        if (!barGroup || !labelGroup || !chart) return;
        barGroup.replaceChildren();
        labelGroup.replaceChildren();

        const year = Number(selectedYear) || now.getFullYear();
        const buckets = Array.from({ length: 12 }, (_, month) => {
            const date = new Date(year, month, 1);
            return { key: monthKey(date), label: date.toLocaleString('en', { month: 'short' }), papers: 0, patents: 0 };
        });
        const byKey = new Map(buckets.map((bucket) => [bucket.key, bucket]));
        entries.forEach((entry) => {
            const bucket = byKey.get(entryMonth(entry));
            if (bucket) bucket[entry.dataset.type === 'PAPER' ? 'papers' : 'patents']++;
        });

        const hasData = buckets.some((bucket) => bucket.papers + bucket.patents > 0);
        chart.classList.toggle('is-empty', !hasData);
        if (!buckets.length) return;
        const maxValue = Math.max(1, ...buckets.map((bucket) => bucket.papers + bucket.patents));
        const axisValues = [maxValue, Math.ceil(maxValue * .66), Math.ceil(maxValue * .33), 0];
        document.querySelectorAll('.chart-y-labels text').forEach((label, index) => { label.textContent = axisValues[index]; });
        const plotWidth = 668;
        const slot = plotWidth / buckets.length;
        const barWidth = Math.max(5, Math.min(20, slot * .24));
        const baseline = 190;
        const maxHeight = 150;
        const makeSvg = (tag, attrs) => {
            const el = document.createElementNS('http://www.w3.org/2000/svg', tag);
            Object.entries(attrs).forEach(([key, value]) => el.setAttribute(key, value));
            return el;
        };
        buckets.forEach((bucket, index) => {
            const center = 42 + slot * index + slot / 2;
            const paperHeight = bucket.papers / maxValue * maxHeight;
            const patentHeight = bucket.patents / maxValue * maxHeight;
            barGroup.append(makeSvg('rect', { x: center - barWidth - 1, y: baseline - paperHeight, width: barWidth, height: Math.max(paperHeight, bucket.papers ? 3 : 0), rx: 3, fill: '#4285d4' }));
            barGroup.append(makeSvg('rect', { x: center + 1, y: baseline - patentHeight, width: barWidth, height: Math.max(patentHeight, bucket.patents ? 3 : 0), rx: 3, fill: '#22a9a1' }));
            const label = makeSvg('text', { x: center, y: 216, 'text-anchor': 'middle' });
            label.textContent = bucket.label;
            labelGroup.append(label);
        });
    };

    yearSelect?.addEventListener('change', () => drawChart(yearSelect.value));
    drawChart(yearSelect?.value);

    entries.forEach((entry, index) => {
        if (index > 4) entry.hidden = true;
    });
});
