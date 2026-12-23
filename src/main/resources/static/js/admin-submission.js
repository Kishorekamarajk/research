document.addEventListener('DOMContentLoaded', () => {
    const topicSection = document.getElementById('new-submission');
    const buttons = [...document.querySelectorAll('.topic-option[data-topic]')];
    const panels = [...document.querySelectorAll('.topic-form-panel')];
    const selectTopic = (topic) => {
        buttons.forEach((button) => {
            const selected = button.dataset.topic === topic;
            button.classList.toggle('is-selected', selected);
            button.setAttribute('aria-selected', String(selected));
        });
        panels.forEach((panel) => {
            const selected = panel.id === `${topic}-form-panel`;
            panel.hidden = !selected;
            panel.querySelectorAll('input,select,textarea,button').forEach((control) => {
                control.disabled = !selected || Boolean(control.closest('[data-config-active="false"]'));
            });
        });
    };
    buttons.forEach((button) => button.addEventListener('click', () => selectTopic(button.dataset.topic)));
    selectTopic(topicSection?.dataset.defaultTopic || 'paper');

    document.querySelectorAll('.admin-user-submission-form').forEach((form) => {
        form.querySelectorAll('.admin-account-picker').forEach((picker) => {
            const input = picker.querySelector('.admin-account-search');
            const emailField = picker.querySelector('input[name="targetEmail"]');
            const options = picker.querySelector('.admin-account-options');
            const buttons = [...picker.querySelectorAll('.admin-account-option')];
            const empty = picker.querySelector('.admin-account-empty');
            const filter = () => {
                const query = input.value.trim().toLocaleLowerCase();
                let matches = 0;
                buttons.forEach((button) => {
                    const found = !query || `${button.dataset.name} ${button.dataset.email}`.toLocaleLowerCase().includes(query);
                    button.hidden = !found;
                    if (found) matches++;
                });
                empty.hidden = matches > 0;
                options.hidden = false;
            };
            input.addEventListener('focus', filter);
            input.addEventListener('input', () => { emailField.value = ''; filter(); });
            buttons.forEach((button) => button.addEventListener('click', () => {
                emailField.value = button.dataset.email;
                input.value = button.dataset.name ? `${button.dataset.name} (${button.dataset.email})` : button.dataset.email;
                options.hidden = true;
            }));
            input.addEventListener('blur', () => window.setTimeout(() => { options.hidden = true; }, 140));
            form.addEventListener('submit', (event) => {
                if (emailField.value) return;
                event.preventDefault();
                input.setCustomValidity('Choose an account from the matching list.');
                input.reportValidity();
                input.addEventListener('input', () => input.setCustomValidity(''), { once: true });
            });
        });
        const suggestionUrl = form.dataset.authorSuggestionsUrl;
        form.querySelectorAll('label').forEach((label) => {
            const field = label.querySelector('input:not([type="hidden"]):not([type="checkbox"]),textarea');
            if (!field) return;
            const key = (field.name || '').replace(/[^a-z]/gi, '').toLowerCase();
            const text = label.textContent.toLowerCase();
            const other = ['otherauthor', 'otherauthors'].includes(key) || text.includes('other author');
            const authorField = other || key === 'firstauthor' || text.includes('first author')
                || key.includes('inventor') || text.includes('inventor');
            if (!authorField) return;
            label.classList.add('author-suggestion-field');
            field.autocomplete = 'off';
            const popup = document.createElement('div');
            popup.className = 'author-suggestion-list';
            popup.hidden = true;
            label.append(popup);
            let request;
            let timer;
            const search = () => {
                window.clearTimeout(timer);
                const parts = other || key.includes('inventor') || text.includes('inventor') ? field.value.split(',') : [field.value];
                const query = (parts.at(-1) || '').trim();
                request?.abort();
                if (!query) { popup.hidden = true; return; }
                timer = window.setTimeout(async () => {
                    request = new AbortController();
                    try {
                        const response = await fetch(`${suggestionUrl}?q=${encodeURIComponent(query)}`, {
                            headers: { Accept: 'application/json' }, credentials: 'same-origin', cache: 'no-store', signal: request.signal
                        });
                        if (!response.ok) throw new Error(`Suggestions failed (${response.status})`);
                        const suggestions = await response.json();
                        const existing = parts.slice(0, -1).map((part) => part.trim().toLowerCase());
                        const matches = (Array.isArray(suggestions) ? suggestions : []).filter((item) =>
                            item.name && !existing.includes(String(item.name).trim().toLowerCase()));
                        popup.replaceChildren(...matches.map((item) => {
                            const option = document.createElement('button');
                            option.type = 'button';
                            option.className = 'author-suggestion-option';
                            const name = document.createElement('span');
                            name.className = 'author-suggestion-name';
                            name.textContent = item.name;
                            option.append(name);
                            if (item.email) {
                                const email = document.createElement('small');
                                email.className = 'author-suggestion-email';
                                email.textContent = item.email;
                                option.append(email);
                            }
                            option.addEventListener('mousedown', (event) => event.preventDefault());
                            option.addEventListener('click', () => {
                                const isList = other || key.includes('inventor') || text.includes('inventor');
                                field.value = isList
                                    ? [...parts.slice(0, -1).map((part) => part.trim()).filter(Boolean), item.name].join(', ')
                                    : item.name;
                                popup.hidden = true;
                                field.dispatchEvent(new Event('change', { bubbles: true }));
                            });
                            return option;
                        }));
                        if (!matches.length) {
                            const empty = document.createElement('div');
                            empty.className = 'author-suggestion-empty';
                            empty.textContent = 'No matching user found';
                            popup.replaceChildren(empty);
                        }
                        popup.hidden = false;
                    } catch (error) {
                        if (error.name !== 'AbortError') popup.hidden = true;
                    }
                }, 120);
            };
            field.addEventListener('input', search);
            field.addEventListener('focus', search);
            field.addEventListener('blur', () => window.setTimeout(() => { popup.hidden = true; }, 150));
        });
    });

    const otherDomain = document.querySelector('#paper-form-panel input[data-other-domain="true"]');
    const otherWrap = document.getElementById('research-domain-other-wrap');
    const otherInput = document.getElementById('research-domain-other');
    otherDomain?.addEventListener('change', () => {
        const enabled = otherDomain.checked && !otherDomain.disabled;
        if (otherWrap) otherWrap.hidden = !otherDomain.checked;
        if (otherInput) { otherInput.disabled = !enabled; otherInput.required = otherDomain.checked; }
    });
});
