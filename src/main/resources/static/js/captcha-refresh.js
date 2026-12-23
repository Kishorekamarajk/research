document.addEventListener('DOMContentLoaded', () => {
    const button = document.getElementById('captcha-refresh');
    const image = document.querySelector('.captcha-image');
    const input = document.getElementById('captcha');
    if (!button || !image || !input) return;

    button.addEventListener('click', async (event) => {
        event.preventDefault();
        event.stopPropagation();
        button.disabled = true;
        try {
            const response = await fetch(`/captcha/refresh?ts=${Date.now()}`, {
                headers: { Accept: 'text/plain' },
                cache: 'no-store'
            });
            if (!response.ok) throw new Error('CAPTCHA refresh failed.');
            const imageData = (await response.text()).trim();
            if (!imageData.startsWith('data:image/png;base64,')) throw new Error('Invalid CAPTCHA image.');
            image.src = imageData;
            input.value = '';
        } catch {
            // Keep the form untouched if refresh fails; never open a field prompt here.
        } finally {
            button.disabled = false;
        }
    });
});
