const form = document.getElementById("lunch-form");
const button = document.getElementById("recommend-button");
const buttonText = document.getElementById("button-text");
const loadingNote = document.getElementById("loading-note");
const initialText = buttonText.textContent;
const initiallyDisabled = button.disabled;

form.addEventListener("submit", () => {
    button.disabled = true;
    buttonText.textContent = "메뉴 고르는 중…";
    loadingNote.hidden = false;
    form.setAttribute("aria-busy", "true");
});

// 브라우저 뒤로 가기 캐시로 복원되더라도 버튼을 다시 사용할 수 있게 한다.
window.addEventListener("pageshow", () => {
    button.disabled = initiallyDisabled;
    buttonText.textContent = initialText;
    loadingNote.hidden = true;
    form.removeAttribute("aria-busy");
});
