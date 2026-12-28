/* Changes the look of the Windows programs that are open: look.exe C:\...\NAME.msstyles C:\...\NAME.colors (barq-look.py makes both).
 * Those that start later read it from the registry, where barq-windows put it before. */
#include <stdio.h>
#include <string.h>
#include <windows.h>

typedef HRESULT(WINAPI *open_theme)(const wchar_t *, const wchar_t *, const wchar_t *, HANDLE *, DWORD);
typedef HRESULT(WINAPI *apply_theme)(HANDLE, char *, HWND);

/* The names that the registry has for the colors of GetSysColor, in the order of their numbers. */
static const char *const NAMES[] = {
    "Scrollbar", "Background", "ActiveTitle", "InactiveTitle", "Menu", "Window", "WindowFrame", "MenuText", "WindowText", "TitleText",
    "ActiveBorder", "InactiveBorder", "AppWorkSpace", "Hilight", "HilightText", "ButtonFace", "ButtonShadow", "GrayText", "ButtonText",
    "InactiveTitleText", "ButtonHilight", "ButtonDkShadow", "ButtonLight", "InfoText", "InfoWindow", "ButtonAlternateFace",
    "HotTrackingColor", "GradientActiveTitle", "GradientInactiveTitle", "MenuHilight", "MenuBar",
};
enum { COLORS = sizeof NAMES / sizeof *NAMES };

/* A program that does not answer is waited for, but all of them together not for more than a few seconds: then they only get told. */
enum { PATIENCE_MS = 4000 };
static ULONGLONG begin;

static void tell(HWND window, UINT message, const wchar_t *what) {
    if (GetTickCount64() - begin < PATIENCE_MS) SendMessageTimeoutW(window, message, 0, (LPARAM)what, SMTO_ABORTIFHUNG, 1000, NULL);
    else if (!what) PostMessageW(window, message, 0, 0);
}

static BOOL CALLBACK inside(HWND window, LPARAM unused) {
    (void)unused;
    tell(window, WM_SYSCOLORCHANGE, NULL);
    return TRUE;
}

/* The lists, fields and buttons of a program keep the colors that they once got, and few programs pass the news on to them. */
static BOOL CALLBACK whole(HWND window, LPARAM unused) {
    if (!IsWindowVisible(window)) return TRUE;
    EnumChildWindows(window, inside, unused);
    RedrawWindow(window, NULL, NULL, RDW_INVALIDATE | RDW_ERASE | RDW_FRAME | RDW_ALLCHILDREN);
    return TRUE;
}

int main(int count, char **words) {
    int numbers[COLORS], have = 0;
    COLORREF colors[COLORS];
    char name[32];
    unsigned red, green, blue;
    wchar_t style[MAX_PATH];
    if (count < 3 || !MultiByteToWideChar(CP_ACP, 0, words[1], -1, style, MAX_PATH)) return 2;
    FILE *file = fopen(words[2], "r");
    while (file && have < COLORS && fscanf(file, " %31[^=]=%u %u %u", name, &red, &green, &blue) == 4)
        for (int i = 0; i < COLORS; i++)
            if (!strcmp(NAMES[i], name)) numbers[have] = i, colors[have++] = RGB(red, green, blue);
    if (file) fclose(file);
    /* These have only numbers on Windows, too. */
    HMODULE themes = LoadLibraryW(L"uxtheme.dll");
    open_theme open = (open_theme)(void *)GetProcAddress(themes, (const char *)2);
    apply_theme apply = (apply_theme)(void *)GetProcAddress(themes, (const char *)4);
    HANDLE theme = NULL;
    HRESULT result = open && apply ? open(style, NULL, NULL, &theme, 0) : E_FAIL;
    if (SUCCEEDED(result)) result = apply(theme, NULL, NULL);
    if (have) SetSysColors(have, numbers, colors);
    begin = GetTickCount64();
    /* Programs with a dark side of their own wait for this. */
    tell(HWND_BROADCAST, WM_SETTINGCHANGE, L"ImmersiveColorSet");
    EnumWindows(whole, 0);
    return FAILED(result);
}
