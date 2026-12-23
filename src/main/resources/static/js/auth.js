document.querySelectorAll("[data-password-toggle]").forEach((button) => {
    button.addEventListener("click", () => {
        const input = document.getElementById(button.dataset.passwordToggle);
        const showing = input.type === "text";
        input.type = showing ? "password" : "text";
        button.textContent = showing ? "Show" : "Hide";
        button.setAttribute("aria-pressed", String(!showing));
        button.setAttribute(
            "aria-label",
            `${showing ? "Show" : "Hide"} ${input.id === "password" ? "password" : "confirm password"}`
        );
    });
});
