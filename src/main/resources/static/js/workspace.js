document.addEventListener('DOMContentLoaded', () => {
    document.querySelectorAll('.record-delete-form').forEach((form) => {
        form.addEventListener('submit', (event) => {
            if (!window.confirm('Delete this record from your account? This cannot be undone.')) event.preventDefault();
        });
    });

    const choices = [...document.querySelectorAll('.topic-option')];
    const panels = [...document.querySelectorAll('.topic-form-panel')];
    const otherDomainCheckbox = document.querySelector('input[data-other-domain="true"]');
    const otherDomainWrap = document.getElementById('research-domain-other-wrap');
    const otherDomainInput = document.getElementById('research-domain-other');
    const syncOtherDomain = () => {
        if (!otherDomainCheckbox || !otherDomainWrap || !otherDomainInput) return;
        const selected = otherDomainCheckbox.checked && !otherDomainCheckbox.disabled;
        otherDomainWrap.hidden = !otherDomainCheckbox.checked;
        otherDomainInput.disabled = !selected;
        otherDomainInput.required = otherDomainCheckbox.checked;
        if (!otherDomainCheckbox.checked) otherDomainInput.value = '';
    };
    if (choices.length) choices[0].tabIndex = 0;

    const selectTopic = (topic, scroll = true) => {
        if (topic !== 'paper' && topic !== 'patent') topic = 'paper';
        choices.forEach((choice) => {
            const selected = Boolean(topic) && choice.dataset.topic === topic;
            choice.classList.toggle('is-selected', selected);
            choice.setAttribute('aria-selected', String(selected));
            choice.tabIndex = selected ? 0 : -1;
        });

        panels.forEach((panel) => {
            const selected = Boolean(topic) && panel.id === `${topic}-form-panel`;
            panel.hidden = !selected;
            panel.querySelectorAll('input, select, textarea, button').forEach((field) => {
                const inactive = field.closest('[data-config-active="false"]');
                field.disabled = !selected || Boolean(inactive);
            });
            panel.querySelectorAll('[data-config-active="false"]').forEach((field) => { field.hidden = true; });
            panel.querySelectorAll('[data-config-active="true"]').forEach((field) => { field.hidden = false; });
        });
        syncOtherDomain();

        if (scroll) document.getElementById(`${topic}-form-panel`)?.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
    };

    choices.forEach((choice, index) => {
        choice.addEventListener('keydown', (event) => {
            if (!['ArrowLeft', 'ArrowRight', 'Home', 'End'].includes(event.key)) return;
            event.preventDefault();
            let nextIndex = index;
            if (event.key === 'ArrowRight') nextIndex = (index + 1) % choices.length;
            if (event.key === 'ArrowLeft') nextIndex = (index - 1 + choices.length) % choices.length;
            if (event.key === 'Home') nextIndex = 0;
            if (event.key === 'End') nextIndex = choices.length - 1;
            choices[nextIndex].focus();
            selectTopic(choices[nextIndex].dataset.topic);
        });
    });
    document.querySelector('.topic-options')?.addEventListener('click', (event) => {
        const choice = event.target.closest('.topic-option[data-topic]');
        if (!choice) return;
        selectTopic(choice.dataset.topic);
    });
    otherDomainCheckbox?.addEventListener('change', syncOtherDomain);

    const defaultTopic = document.getElementById('new-submission')?.dataset.defaultTopic || 'paper';
    selectTopic(defaultTopic, false);

    const paperTitle = document.querySelector('#paper-form-panel input[name="title"]');
    const paperForm = document.querySelector('#paper-form-panel form');
    if (paperForm?.dataset.editFields) {
        try {
            const values = JSON.parse(paperForm.dataset.editFields);
            const normalize = (value) => String(value || '').toLowerCase().replace(/[^a-z0-9]/g, '');
            Object.entries(values).forEach(([name, value]) => {
                const key = normalize(name);
                [...paperForm.elements].filter((field) => field.name && normalize(field.name) === key).forEach((field) => {
                    const text = String(value ?? '');
                    if (field.type === 'checkbox') field.checked = text.split(',').map((part) => part.trim()).includes(field.value);
                    else if (field.tagName === 'SELECT') {
                        const option = [...field.options].find((item) => normalize(item.value) === normalize(text));
                        if (option) field.value = option.value;
                        else if (text) { field.add(new Option(text, text)); field.value = text; }
                    } else field.value = text;
                });
            });
            const selectedDomain = [...paperForm.querySelectorAll('input[name="researchDomains"]:checked')]
                .some((field) => field.dataset.otherDomain === 'true');
            if (selectedDomain && otherDomainWrap && otherDomainInput) {
                otherDomainWrap.hidden = false;
                otherDomainInput.disabled = false;
                otherDomainInput.required = true;
            }
        } catch (error) {
            console.error('Could not load paper submission for editing.', error);
        }
    }
    const paperTitleOptions = document.getElementById('paper-title-suggestions');
    const paperTitleMatches = new Map();
    let autoFilledValues = new Map();
    let suggestionTimer;
    let suggestionRequest;
    paperTitle?.addEventListener('input', () => {
        window.clearTimeout(suggestionTimer);
        suggestionRequest?.abort();
        const query = paperTitle.value.trim();
        const matchedPaper = paperTitleMatches.get(query.toLocaleLowerCase());
        if (matchedPaper) {
            const form = document.querySelector('#paper-form-panel form');
            form?.querySelectorAll('[data-paper-author-role="first"]').forEach((field) => {
                field.readOnly = true;
                field.setAttribute('aria-readonly', 'true');
                field.dataset.existingPaperAuthor = 'true';
            });
            const values = matchedPaper.fields && typeof matchedPaper.fields === 'object'
                ? matchedPaper.fields
                : { firstAuthor: matchedPaper.firstAuthor, otherAuthors: matchedPaper.otherAuthors };
            Object.entries(values).forEach(([name, value]) => {
                const normalizeField = (text) => String(text || '').toLowerCase().replace(/[^a-z0-9]/g, '');
                const key = normalizeField(name);
                const fields = [...(form?.elements || [])].filter((field) => {
                    if (!field.name) return false;
                    const fieldKey = normalizeField(field.name);
                    if (fieldKey === key) return true;
                    return key === 'category' && (fieldKey.includes('category')
                        || normalizeField(field.closest('label')?.textContent).includes('category'));
                });
                if (!fields.length) return;
                const fieldValue = String(value ?? '');
                const selectedValues = new Set(fieldValue.split(',').map((part) => part.trim()).filter(Boolean));
                fields.forEach((field) => {
                    if (field.type === 'checkbox') field.checked = selectedValues.has(field.value);
                    else if (field.tagName === 'SELECT') {
                        const normalizedValue = normalizeField(fieldValue);
                        const matchingOption = [...field.options].find((option) =>
                            option.value.trim().toLocaleLowerCase() === fieldValue.trim().toLocaleLowerCase()
                            || normalizeField(option.value) === normalizedValue);
                        if (matchingOption) field.value = matchingOption.value;
                        else if (fieldValue) {
                            field.add(new Option(fieldValue, fieldValue));
                            field.value = fieldValue;
                        }
                    } else if (field.type === 'month' && /^\d{4}$/.test(fieldValue.trim())) {
                        field.value = `${fieldValue.trim()}-01`;
                    } else field.value = fieldValue;
                });
            });
            autoFilledValues = new Map([...form.elements].filter((field) => field.name && field.name !== 'title')
                .map((field) => [field, field.type === 'checkbox' ? field.checked : field.value]));
        } else if (autoFilledValues.size) {
            document.querySelectorAll('#paper-form-panel [data-paper-author-role="first"][data-existing-paper-author="true"]').forEach((field) => {
                field.readOnly = false;
                field.removeAttribute('aria-readonly');
                delete field.dataset.existingPaperAuthor;
            });
            autoFilledValues.forEach((value, field) => {
                const current = field.type === 'checkbox' ? field.checked : field.value;
                if (current === value) {
                    if (field.type === 'checkbox') field.checked = false;
                    else field.value = '';
                }
            });
            autoFilledValues.clear();
        } else {
            document.querySelectorAll('#paper-form-panel [data-paper-author-role="first"][data-existing-paper-author="true"]').forEach((field) => {
                field.readOnly = false;
                field.removeAttribute('aria-readonly');
                delete field.dataset.existingPaperAuthor;
            });
        }
        if (query.length < 2) {
            paperTitleOptions?.replaceChildren();
            return;
        }
        suggestionTimer = window.setTimeout(async () => {
            suggestionRequest = new AbortController();
            try {
                const response = await fetch(`/api/paper-title-suggestions?q=${encodeURIComponent(query)}`, {
                    headers: { Accept: 'application/json' },
                    signal: suggestionRequest.signal
                });
                if (!response.ok) return;
                const suggestions = await response.json();
                if (!Array.isArray(suggestions) || !paperTitleOptions) return;
                paperTitleMatches.clear();
                paperTitleOptions.replaceChildren(...suggestions.map((suggestion) => {
                    const option = document.createElement('option');
                    option.value = String(suggestion.title);
                    paperTitleMatches.set(option.value.trim().toLocaleLowerCase(), suggestion);
                    return option;
                }));
            } catch (error) {
                if (error.name !== 'AbortError') paperTitleOptions?.replaceChildren();
            }
        }, 180);
    });

    const patentTitle = document.querySelector('#patent-form-panel input[name="title"]');
    const patentTitleOptions = document.getElementById('patent-title-suggestions');
    const patentTitleMatches = new Map();
    let patentAutoFilledValues = new Map();
    let patentLastFilledTitle = '';
    const fillPatentFromSuggestion = (matchedPatent) => {
        const form = document.querySelector('#patent-form-panel form');
        if (!form || !matchedPatent) return;
        const fields = matchedPatent.fields || matchedPatent;
        const aliases = {
            patentid: ['patentid', 'id'], patentnumber: ['patentnumber', 'number'],
            inventor: ['inventor', 'inventors'], fileddate: ['fileddate', 'filingdate'],
            patentfilingcountry: ['patentfilingcountry', 'country', 'filingcountry'], status: ['status']
        };
        const normalizedFields = new Map(Object.entries(fields).map(([key, value]) => [key.toLowerCase().replace(/[^a-z0-9]/g, ''), value]));
        const setField = (target, value) => {
            if (!target || typeof target.length === 'number' || value == null) return;
            const fieldValue = String(value);
            if (target.tagName === 'SELECT') {
                const option = [...target.options].find((item) => item.value.trim().toLocaleLowerCase() === fieldValue.trim().toLocaleLowerCase());
                if (option) target.value = option.value;
                else if (fieldValue) { target.add(new Option(fieldValue, fieldValue)); target.value = fieldValue; }
            } else target.value = fieldValue;
            target.dispatchEvent(new Event('input', { bubbles: true }));
            target.dispatchEvent(new Event('change', { bubbles: true }));
        };
        Object.entries(aliases).forEach(([name, keys]) => {
            const value = keys.map((key) => normalizedFields.get(key)).find((item) => item !== undefined);
            setField(form.elements.namedItem(name), value);
        });
        normalizedFields.forEach((value, key) => {
            if (['title', 'patenttitle', 'type'].includes(key)) return;
            const target = [...form.elements].find((field) => field.name && field.name.toLowerCase().replace(/[^a-z0-9]/g, '') === key);
            setField(target, value);
        });
        patentAutoFilledValues = new Map([...form.elements].filter((field) => field.name && field.name !== 'title')
            .map((field) => [field, field.value]));
        patentLastFilledTitle = matchedPatent.title.trim().toLocaleLowerCase();
    };
    const patentEditForm = document.querySelector('#patent-form-panel form');
    if (patentEditForm?.dataset.editFields) {
        try {
            const fields = JSON.parse(patentEditForm.dataset.editFields);
            fillPatentFromSuggestion({ title: fields.title || fields.patentTitle || '', fields });
        } catch (error) {
            console.error('Could not load patent submission for editing.', error);
        }
    }
    let patentSuggestionTimer;
    let patentSuggestionRequest;
    patentTitle?.addEventListener('input', () => {
        window.clearTimeout(patentSuggestionTimer);
        patentSuggestionRequest?.abort();
        const query = patentTitle.value.trim();
        const matchedPatent = patentTitleMatches.get(query.toLocaleLowerCase());
        if (matchedPatent) {
            fillPatentFromSuggestion(matchedPatent);
        } else if (patentAutoFilledValues.size && query.toLocaleLowerCase() !== patentLastFilledTitle) {
            patentAutoFilledValues.forEach((value, field) => { if (field.value === value) field.value = ''; });
            patentAutoFilledValues.clear();
            patentLastFilledTitle = '';
        }
        if (query.length < 2 || !patentTitleOptions) {
            patentTitleOptions?.replaceChildren();
            return;
        }
        patentSuggestionTimer = window.setTimeout(async () => {
            patentSuggestionRequest = new AbortController();
            try {
                const response = await fetch(`/api/patent-title-suggestions?q=${encodeURIComponent(query)}`, {
                    headers: { Accept: 'application/json' },
                    signal: patentSuggestionRequest.signal
                });
                if (!response.ok) return;
                const suggestions = await response.json();
                if (!Array.isArray(suggestions) || !patentTitleOptions) return;
                patentTitleOptions.replaceChildren(...suggestions.map((suggestion) => {
                    const option = document.createElement('option');
                    option.value = String(suggestion.title);
                    patentTitleMatches.set(option.value.trim().toLocaleLowerCase(), suggestion);
                    return option;
                }));
            } catch (error) {
                if (error.name !== 'AbortError') patentTitleOptions?.replaceChildren();
            }
        }, 180);
    });
    const resolveSelectedPatent = async () => {
        const title = patentTitle?.value.trim();
        if (!title) return;
        const key = title.toLocaleLowerCase();
        const cached = patentTitleMatches.get(key);
        if (cached) { fillPatentFromSuggestion(cached); return; }
        try {
            const response = await fetch(`/api/patent-title-suggestions?q=${encodeURIComponent(title)}`, { headers: { Accept: 'application/json' }, cache: 'no-store' });
            if (!response.ok) return;
            const suggestions = await response.json();
            if (!Array.isArray(suggestions)) return;
            const selected = suggestions.find((item) => String(item.title || '').trim().toLocaleLowerCase() === key);
            if (selected && patentTitle?.value.trim().toLocaleLowerCase() === key) {
                patentTitleMatches.set(key, selected);
                fillPatentFromSuggestion(selected);
            }
        } catch (error) {
            console.warn('Unable to load the selected patent details.', error);
        }
    };
    patentTitle?.addEventListener('change', resolveSelectedPatent);
    patentTitle?.addEventListener('focusout', resolveSelectedPatent);
    patentTitle?.addEventListener('blur', resolveSelectedPatent);

    const paperForm = document.querySelector('#paper-form-panel form');
    const patentForm = document.querySelector('#patent-form-panel form');
    const paperValidationMessage = paperForm?.querySelector('.paper-validation-message');
    const successDialog = document.getElementById('paper-success-dialog');
    const closeSuccessDialog = () => successDialog?.close();
    successDialog?.querySelector('.submission-success-close')?.addEventListener('click', closeSuccessDialog);
    successDialog?.querySelector('.submission-success-action')?.addEventListener('click', closeSuccessDialog);
    successDialog?.addEventListener('click', (event) => { if (event.target === successDialog) closeSuccessDialog(); });

    const hasMultipleAuthors = (value) => /[,;&\r\n]|\band\b/i.test(String(value || '').trim());
    const hasDisallowedAuthorConjunction = (value) => /&|\band\b/i.test(String(value || '').trim());
    const allowedPatentStatuses = new Set([
        'Filed / application submitted',
        'Pending / under examination',
        'Granted / patent approved'
    ]);
    const todayIso = () => {
        const now = new Date();
        return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')}`;
    };
    const isValidIsoDate = (value) => {
        const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value);
        if (!match) return false;
        const year = Number(match[1]);
        const month = Number(match[2]);
        const day = Number(match[3]);
        const date = new Date(Date.UTC(year, month - 1, day));
        return date.getUTCFullYear() === year && date.getUTCMonth() === month - 1 && date.getUTCDate() === day;
    };
    const fieldDisplayLabel = (field) => {
        if (field.dataset.fieldLabel) return field.dataset.fieldLabel.trim();
        const label = field.closest('label');
        return (label?.querySelector('.paper-field-label-text')?.textContent || label?.textContent || field.name || 'This field')
            .replace('*', '').trim();
    };
    const clearFormErrors = (form) => {
        form?.querySelectorAll('.field-invalid').forEach((field) => field.classList.remove('field-invalid'));
        form?.querySelectorAll('[aria-invalid="true"]').forEach((field) => field.removeAttribute('aria-invalid'));
        form?.querySelectorAll('.paper-field-error').forEach((error) => error.remove());
        if (form === paperForm && paperValidationMessage) {
            paperValidationMessage.hidden = true;
            paperValidationMessage.textContent = '';
            paperValidationMessage.classList.remove('is-success');
        }
    };
    const clearFieldError = (form, field) => {
        field.classList.remove('field-invalid');
        field.removeAttribute('aria-invalid');
        field.removeAttribute('aria-describedby');
        const container = field.closest('label') || field.closest('fieldset') || field.parentElement;
        container?.querySelector('.paper-field-error')?.remove();
        if (form === paperForm && !paperForm.querySelector('.field-invalid') && paperValidationMessage) {
            paperValidationMessage.hidden = true;
        }
    };
    const markFieldError = (field, message, index = 0) => {
        field.classList.add('field-invalid');
        field.setAttribute('aria-invalid', 'true');
        const container = field.closest('label') || field.closest('fieldset') || field.parentElement;
        container?.querySelector('.paper-field-error')?.remove();
        const hint = document.createElement('small');
        hint.className = 'paper-field-error';
        hint.textContent = message;
        hint.id = `field-error-${field.name || 'field'}-${index}`.replace(/[^a-z0-9_-]/gi, '-');
        container?.append(hint);
        field.setAttribute('aria-describedby', hint.id);
    };
    const showPaperError = (message, field) => {
        clearFormErrors(paperForm);
        const fields = /profile name/i.test(message)
            ? [...paperForm.querySelectorAll('[data-paper-author-role="first"], [data-paper-author-role="other"], [name="otherAuthors"]')]
            : [field].filter(Boolean);
        fields.forEach((target, index) => markFieldError(target, message, index));
        const first = fields[0];
        first?.scrollIntoView({ behavior: 'smooth', block: 'center' });
        first?.focus({ preventScroll: true });
    };
    const validateSingleField = (form, field) => {
        if (field.disabled || field.type === 'hidden' || field.type === 'checkbox') return null;
        const label = fieldDisplayLabel(field);
        const rawValue = field.value ?? '';
        const value = rawValue.trim();
        const fieldType = (field.dataset.fieldType || field.type || 'TEXT').toUpperCase();

        if (field.id === 'research-domain-other' && otherDomainCheckbox?.checked) {
            if (!value) return 'Specify the other research domain you selected.';
            if (value.length > 200) return 'Other research domain must be 200 characters or fewer.';
            return null;
        }
        if (field.validity?.badInput) {
            return fieldType === 'NUMBER'
                ? `Enter a valid number for ${label}.`
                : `Enter a valid value for ${label}.`;
        }
        if (field.required && !value) {
            if (field.name === 'status') return 'Choose a patent status.';
            if (field.tagName === 'SELECT') return `Select a value for ${label}.`;
            return `${label} is required.`;
        }
        if (!value) return null;

        const maxLen = field.maxLength > 0 ? field.maxLength : 2000;
        if (value.length > maxLen) {
            return `${label} must be ${maxLen} characters or fewer.`;
        }
        if (fieldType === 'EMAIL' && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value)) {
            return `Enter a valid email address for ${label}.`;
        }
        if (fieldType === 'NUMBER' && !/^-?\d+(\.\d+)?$/.test(value)) {
            return `Enter a valid number for ${label}.`;
        }
        if (fieldType === 'DATE') {
            if (!isValidIsoDate(value)) return `${label} must be a valid date (YYYY-MM-DD).`;
            const year = Number(value.slice(0, 4));
            if (year < 1900 || year > 2100) return `${label} year must be between 1900 and 2100.`;
            if (form === patentForm && field.name === 'filedDate' && value > todayIso()) {
                return 'Filed Date cannot be in the future.';
            }
        }
        if (fieldType === 'MONTH') {
            if (!/^\d{4}-(0[1-9]|1[0-2])$/.test(value)) return `${label} must be a valid month and year (YYYY-MM).`;
            const year = Number(value.slice(0, 4));
            if (year < 1900 || year > 2100) return `${label} year must be between 1900 and 2100.`;
        }
        if (form === patentForm && field.name === 'status' && !allowedPatentStatuses.has(value)) {
            return 'Choose a patent status.';
        }
        if (form === paperForm && field.dataset.paperAuthorRole === 'first' && !field.readOnly && hasMultipleAuthors(value)) {
            return 'Only one name is allowed in First author. Add extra names in Other authors.';
        }
        if (form === paperForm && (field.dataset.paperAuthorRole === 'other' || field.name === 'otherAuthors') && hasDisallowedAuthorConjunction(value)) {
            return "Other authors: separate multiple names with commas (do not use 'and' or '&').";
        }
        return null;
    };
    const validateFormFields = (form) => {
        clearFormErrors(form);
        const invalidFields = [];
        [...form.querySelectorAll('input, select, textarea')].forEach((field) => {
            const error = validateSingleField(form, field);
            if (error) {
                markFieldError(field, error, invalidFields.length);
                invalidFields.push(field);
            }
        });
        if (invalidFields.length) {
            invalidFields[0].scrollIntoView({ behavior: 'smooth', block: 'center' });
            invalidFields[0].focus({ preventScroll: true });
            return false;
        }
        return true;
    };
    [paperForm, patentForm].filter(Boolean).forEach((form) => {
        form.addEventListener('input', (event) => {
            if (event.target.matches('input, select, textarea')) clearFieldError(form, event.target);
        });
        form.addEventListener('change', (event) => {
            if (event.target.matches('input, select, textarea')) clearFieldError(form, event.target);
        });
    });
    const findErrorField = (form, message) => {
        const lower = message.toLocaleLowerCase();
        if (lower.includes('first author')) return form.querySelector('[data-paper-author-role="first"]');
        if (lower.includes('other author')) return form.querySelector('[data-paper-author-role="other"], [name="otherAuthors"]');
        if (lower.includes('domain')) return form.querySelector('#research-domain-other:not(:disabled)') || form.querySelector('[name="researchDomains"]');
        const candidates = [...form.querySelectorAll('[data-field-label]')]
            .sort((a, b) => (b.dataset.fieldLabel?.length || 0) - (a.dataset.fieldLabel?.length || 0));
        const matched = candidates.find((el) => lower.includes(String(el.dataset.fieldLabel || '').trim().toLocaleLowerCase()));
        return matched || form.elements.namedItem('title');
    };
    paperForm?.addEventListener('submit', async (event) => {
        event.preventDefault();
        if (!validateFormFields(paperForm)) return;
        const submitButton = paperForm.querySelector('[type="submit"]');
        if (submitButton) submitButton.disabled = true;
        try {
            const response = await fetch(paperForm.action, {
                method: 'POST', body: new FormData(paperForm),
                headers: { 'X-Requested-With': 'XMLHttpRequest' }, credentials: 'same-origin'
            });
            const html = await response.text();
            const documentResult = new DOMParser().parseFromString(html, 'text/html');
            const error = documentResult.querySelector('.error-notice');
            if (error) {
                const message = error.textContent.trim();
                showPaperError(message, findErrorField(paperForm, message));
            } else {
                const success = documentResult.querySelector('.notice.success');
                paperForm.reset();
                syncOtherDomain();
                const message = success?.textContent.trim() || 'Your paper information has been saved.';
                const messageNode = document.getElementById('paper-success-message');
                if (messageNode) messageNode.textContent = message;
                successDialog?.showModal();
            }
        } catch {
            showPaperError('The paper could not be saved. Check your connection and try again.', paperForm.querySelector('[name="title"]'));
        } finally {
            if (submitButton) submitButton.disabled = false;
        }
    });
    patentForm?.addEventListener('submit', (event) => {
        if (!validateFormFields(patentForm)) event.preventDefault();
    });

    const authorOptions = document.getElementById('paper-author-suggestions');
    const authorSuggestionsUrl = document.querySelector('#paper-form-panel .research-form')?.dataset.authorSuggestionsUrl || '/api/author-suggestions';
    document.querySelectorAll('#paper-form-panel .research-form label').forEach((label) => {
        const input = label.querySelector('input:not([type="checkbox"]):not([type="hidden"])');
        if (!input) return;
        const key = (input.name || '').replace(/[^a-z]/gi, '').toLowerCase();
        const labelText = label.textContent.toLocaleLowerCase();
        const isFirstAuthor = key === 'firstauthor' || labelText.includes('first author');
        const isOtherAuthor = key === 'otherauthor' || key === 'otherauthors' || labelText.includes('other author');
        if (!isFirstAuthor && !isOtherAuthor) return;
        input.dataset.paperAuthorRole = isFirstAuthor ? 'first' : 'other';
        input.removeAttribute('list');
        input.setAttribute('autocomplete', 'off');
    });
    const authorInputs = document.querySelectorAll('#paper-form-panel [data-paper-author-role="first"], #paper-form-panel [data-paper-author-role="other"], #paper-form-panel [name="otherAuthors"]');
    authorInputs.forEach((input) => {
        const isOtherAuthor = input.dataset.paperAuthorRole === 'other' || input.name === 'otherAuthors';
        const label = input.closest('label');
        if (!label) return;
        label.classList.add('author-suggestion-field');
        const popup = document.createElement('div');
        popup.className = 'author-suggestion-list';
        popup.hidden = true;
        label.append(popup);
        let request;
        const updateSuggestions = async () => {
            const authorParts = isOtherAuthor ? input.value.split(',') : [input.value];
            const query = authorParts.at(-1).trim();
            request?.abort();
            request = new AbortController();
            try {
                const response = await fetch(`${authorSuggestionsUrl}?q=${encodeURIComponent(query)}`, {
                    headers: { Accept: 'application/json' }, credentials: 'same-origin', signal: request.signal
                });
                if (!response.ok) throw new Error(`Author suggestions request failed (${response.status})`);
                if (!(response.headers.get('content-type') || '').includes('application/json')) {
                    throw new Error('Author suggestions endpoint did not return JSON');
                }
                const suggestions = await response.json();
                const existing = authorParts.slice(0, -1).map((part) => part.trim().toLocaleLowerCase());
                const names = (Array.isArray(suggestions) ? suggestions : []).map((item) => ({
                    name: typeof item === 'string' ? item : String(item.name || ''),
                    email: typeof item === 'string' ? '' : String(item.email || '')
                })).filter((item) => item.name && !existing.includes(item.name.trim().toLocaleLowerCase()));
                popup.replaceChildren(...names.map(({ name, email }) => {
                    const option = document.createElement('button');
                    option.type = 'button';
                    option.className = 'author-suggestion-option';
                    const username = document.createElement('span');
                    username.className = 'author-suggestion-name';
                    username.textContent = name;
                    option.append(username);
                    if (email) {
                        const emailLabel = document.createElement('small');
                        emailLabel.className = 'author-suggestion-email';
                        emailLabel.textContent = email;
                        option.append(emailLabel);
                    }
                    option.addEventListener('mousedown', (event) => event.preventDefault());
                    option.addEventListener('click', () => {
                        if (isOtherAuthor) {
                            const previous = input.value.split(',').slice(0, -1).map((part) => part.trim()).filter(Boolean);
                            input.value = [...previous, name].join(', ');
                        } else {
                            input.value = name;
                        }
                        popup.hidden = true;
                        input.dispatchEvent(new Event('change', { bubbles: true }));
                    });
                    return option;
                }));
                if (!names.length) {
                    const empty = document.createElement('div');
                    empty.className = 'author-suggestion-empty';
                    empty.textContent = query ? 'No matching users found' : 'Type a username or email';
                    popup.replaceChildren(empty);
                }
                popup.hidden = false;
            } catch (error) {
                if (error.name !== 'AbortError') {
                    const message = document.createElement('div');
                    message.className = 'author-suggestion-empty';
                    message.textContent = 'Could not load author suggestions. Please try again.';
                    popup.replaceChildren(message);
                    popup.hidden = false;
                }
            }
        };
        if (!isOtherAuthor) {
            input.addEventListener('keydown', (event) => {
                if (event.key === ',' || event.key === ';' || event.key === '&') {
                    event.preventDefault();
                    showPaperError('Only one name is allowed in First author. Add extra names in Other authors.', input);
                }
            });
            input.addEventListener('paste', (event) => {
                const pasted = event.clipboardData?.getData('text') || '';
                if (hasMultipleAuthors(pasted)) {
                    event.preventDefault();
                    showPaperError('Only one name is allowed in First author. Add extra names in Other authors.', input);
                }
            });
        }
        input.addEventListener('input', updateSuggestions);
        input.addEventListener('focus', updateSuggestions);
        input.addEventListener('blur', () => window.setTimeout(() => { popup.hidden = true; }, 120));
    });

    const patentInventor = document.querySelector('#patent-form-panel [name="inventor"]');
    const patentInventorOptions = document.getElementById('patent-inventor-suggestions');
    let patentInventorTimer;
    let patentInventorRequest;
    patentInventor?.addEventListener('input', () => {
        window.clearTimeout(patentInventorTimer);
        patentInventorRequest?.abort();
        const authorParts = patentInventor.value.split(',');
        const query = authorParts.at(-1).trim();
        if (!query || !patentInventorOptions) {
            patentInventorOptions?.replaceChildren();
            return;
        }
        patentInventorTimer = window.setTimeout(async () => {
            patentInventorRequest = new AbortController();
            try {
                const response = await fetch(`/api/author-suggestions?q=${encodeURIComponent(query)}`, {
                    headers: { Accept: 'application/json' }, signal: patentInventorRequest.signal
                });
                if (!response.ok) return;
                const suggestions = await response.json();
                if (!Array.isArray(suggestions)) return;
                patentInventorOptions.replaceChildren(...suggestions.map((suggestion) => {
                    const option = document.createElement('option');
                    const name = typeof suggestion === 'string' ? suggestion : String(suggestion.name || '');
                    const email = typeof suggestion === 'string' ? '' : String(suggestion.email || '');
                    option.value = [...authorParts.slice(0, -1).map((part) => part.trim()), name].filter(Boolean).join(', ');
                    if (email) option.label = `${name} · ${email}`;
                    return option;
                }).filter((option) => option.value));
            } catch (error) {
                if (error.name !== 'AbortError') patentInventorOptions?.replaceChildren();
            }
        }, 180);
    });

    const filterButtons = [...document.querySelectorAll('[data-history-filter]')];
    const historyRows = [...document.querySelectorAll('[data-history-type]')];
    const searchInput = document.getElementById('records-search-input');
    const clearSearch = document.getElementById('records-search-clear');
    const pagination = document.getElementById('records-pagination');
    const pageStatus = document.getElementById('records-page-status');
    const previousPage = document.getElementById('records-page-previous');
    const nextPage = document.getElementById('records-page-next');
    const pageSize = 10;
    let activeFilter = 'ALL';
    let currentPage = 1;
    const renderHistory = () => {
        const query = searchInput?.value.trim().toLocaleLowerCase() || '';
        const matches = historyRows.filter((row) => {
            const typeMatches = activeFilter === 'ALL' || row.dataset.historyType === activeFilter;
            const searchMatches = !query || (row.dataset.search || row.textContent).toLocaleLowerCase().includes(query);
            return typeMatches && searchMatches;
        });
        const pageCount = Math.max(1, Math.ceil(matches.length / pageSize));
        currentPage = Math.min(currentPage, pageCount);
        const pageStart = (currentPage - 1) * pageSize;
        const pageRows = new Set(matches.slice(pageStart, pageStart + pageSize));
        historyRows.forEach((row) => { row.hidden = !pageRows.has(row); });

        const empty = document.querySelector('.records-no-match');
        if (empty) {
            empty.textContent = query ? 'No submissions match your search.' : 'No records in this category.';
            empty.hidden = matches.length > 0;
        }
        if (pagination) pagination.hidden = matches.length <= pageSize;
        if (pageStatus) pageStatus.textContent = `Page ${currentPage} of ${pageCount} · ${matches.length} records`;
        if (previousPage) previousPage.disabled = currentPage <= 1;
        if (nextPage) nextPage.disabled = currentPage >= pageCount;
    };
    filterButtons.forEach((button) => button.addEventListener('click', () => {
        activeFilter = button.dataset.historyFilter;
        currentPage = 1;
        filterButtons.forEach((item) => item.classList.toggle('is-current', item === button));
        renderHistory();
    }));
    searchInput?.addEventListener('input', () => { currentPage = 1; renderHistory(); });
    clearSearch?.addEventListener('click', () => {
        if (!searchInput) return;
        searchInput.value = '';
        currentPage = 1;
        searchInput.focus();
        renderHistory();
    });
    previousPage?.addEventListener('click', () => { currentPage--; renderHistory(); });
    nextPage?.addEventListener('click', () => { currentPage++; renderHistory(); });
    if (historyRows.length) renderHistory();
    const requestedType = new URLSearchParams(window.location.search).get('type');
    if (requestedType) {
        filterButtons.find((button) => button.dataset.historyFilter === requestedType.toUpperCase())?.click();
    }

    const detailsModal = document.getElementById('submission-details-modal');
    const detailsBody = document.getElementById('submission-details-body');
    if (detailsModal && detailsBody) {
        const closeButton = detailsModal.querySelector('.submission-details-close');
        const typeLabel = document.getElementById('submission-details-type');
        const labelFor = (key) => key.replace(/([a-z0-9])([A-Z])/g, '$1 $2')
            .replace(/[_-]+/g, ' ').replace(/^./, (letter) => letter.toUpperCase());

        document.querySelectorAll('.record-entry-details-button').forEach((button) => {
            button.addEventListener('click', () => {
                detailsBody.replaceChildren();
                const title = button.dataset.recordTitle || 'Submission details';
                document.getElementById('submission-details-title').textContent = title;
                const type = button.dataset.recordType || '';
                typeLabel.textContent = type ? `${type === 'PAPER' ? 'Paper' : 'Patent'} information` : '';
                let details;
                try {
                    details = JSON.parse(button.dataset.details || '{}');
                } catch {
                    details = null;
                }
                const rows = [['Title', title]];
                if (details && typeof details === 'object' && !Array.isArray(details)) {
                    const normalize = (key) => key.toLowerCase().replace(/[^a-z0-9]/g, '');
                    const aliases = {
                        papertitle: 'title', title: 'title', paperbelongstodomains: 'domains', researchdomains: 'domains',
                        papername: 'venue', venue: 'venue', publicationname: 'publication', publication: 'publication',
                        publicationyear: 'publicationdate', publicationmonth: 'publicationdate', publicationmonthandyear: 'publicationdate', publicationyearmonth: 'publicationdate',
                        firstauthor: 'firstauthor', otherauthor: 'otherauthors', otherauthors: 'otherauthors',
                        patenttitle: 'patenttitle', titleofpatent: 'patenttitle', patentnumber: 'patentnumber', patentid: 'patentnumber',
                        inventor: 'inventors', inventors: 'inventors', country: 'country', patentfilingcountry: 'country',
                        status: 'status', patentstatus: 'status', fileddate: 'fileddate', applicationdate: 'fileddate'
                    };
                    const seen = new Set(['title']);
                    const entries = Object.entries(details);
                    const completeDate = entries.find(([key]) => ['publicationmonthandyear', 'publicationyearmonth'].includes(normalize(key)))?.[1];
                    const year = entries.find(([key]) => normalize(key) === 'publicationyear')?.[1];
                    const month = entries.find(([key]) => normalize(key) === 'publicationmonth')?.[1];
                    const publicationDate = completeDate || [year, month].filter(Boolean).join('-');
                    entries.forEach(([key, value]) => {
                        const normalized = normalize(key);
                        const group = aliases[normalized] || normalized;
                        if (group === 'title' || seen.has(group)) return;
                        const displayValue = group === 'publicationdate' ? publicationDate : value;
                        if (displayValue == null || String(displayValue).trim() === '') return;
                        seen.add(group);
                        rows.push([labelFor(key), String(displayValue)]);
                    });
                } else {
                    rows.push(['Details', 'The submitted details could not be displayed.']);
                }
                const submittedBy = button.dataset.submittedBy?.trim();
                if (submittedBy) rows.push(['Submitted by', submittedBy]);
                const updatedBy = button.dataset.updatedBy?.trim();
                if (updatedBy) rows.push(['Updated by', updatedBy]);
                rows.forEach(([label, value]) => {
                    const row = document.createElement('tr');
                    const heading = document.createElement('th');
                    const cell = document.createElement('td');
                    heading.scope = 'row';
                    heading.textContent = label;
                    cell.textContent = value;
                    row.append(heading, cell);
                    detailsBody.append(row);
                });
                detailsModal.showModal();
            });
        });
        closeButton?.addEventListener('click', () => detailsModal.close());
        detailsModal.addEventListener('click', (event) => {
            if (event.target === detailsModal) detailsModal.close();
        });
    }
});
