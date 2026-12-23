document.addEventListener('DOMContentLoaded', () => {
    const input = document.getElementById('name-record-user-search');
    const options = document.getElementById('name-record-options');
    if (!input || !options) return;
    let request;
    let timer;
    const search = () => {
        window.clearTimeout(timer);
        request?.abort();
        const query = input.value.trim();
        if (!query) { options.hidden = true; return; }
        timer = window.setTimeout(async () => {
            request = new AbortController();
            try {
                const response = await fetch(`/admin/api/name-records/users?q=${encodeURIComponent(query)}`, {
                    headers: { Accept: 'application/json' }, credentials: 'same-origin', cache: 'no-store', signal: request.signal
                });
                if (!response.ok) throw new Error(`User search failed (${response.status})`);
                const users = await response.json();
                options.replaceChildren(...users.map((user) => {
                    const option = document.createElement('button');
                    option.type = 'button';
                    option.className = 'name-record-option';
                    const name = document.createElement('strong');
                    name.textContent = user.name || user.email;
                    const email = document.createElement('small');
                    email.textContent = user.email || '';
                    option.append(name, email);
                    option.addEventListener('mousedown', (event) => event.preventDefault());
                    option.addEventListener('click', () => {
                        window.location.assign(`/admin/name-records?email=${encodeURIComponent(user.email)}`);
                    });
                    return option;
                }));
                if (!users.length) {
                    const empty = document.createElement('p');
                    empty.className = 'admin-account-empty';
                    empty.textContent = 'No matching users found.';
                    options.append(empty);
                }
                options.hidden = false;
            } catch (error) {
                if (error.name !== 'AbortError') options.hidden = true;
            }
        }, 140);
    };
    input.addEventListener('input', search);
    input.addEventListener('focus', search);
    input.addEventListener('keydown', (event) => {
        if (event.key === 'Escape') options.hidden = true;
    });
    input.addEventListener('blur', () => window.setTimeout(() => { options.hidden = true; }, 140));
});
