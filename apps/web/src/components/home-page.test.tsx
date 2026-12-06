import { afterEach, beforeEach, describe, expect, it } from "vitest";
import {
  cleanup,
  fireEvent,
  render,
  screen,
  within,
} from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { HomePage } from "./home-page";
import { DashboardProvider } from "./dashboard-provider";
import { ThemeProvider } from "./theme-provider";
import { HOME_PLAN_STORAGE_KEY } from "@/lib/home";
import { LibraryPage } from "./library-page";
import MockAdapter from "axios-mock-adapter";
import { api } from "@/lib/api/client";
import { demoProfile } from "@/lib/api/demo";

beforeEach(() => localStorage.clear());
afterEach(cleanup);

function mount(entry = "/home?source=demo", page = <HomePage />) {
  return render(
    <QueryClientProvider
      client={
        new QueryClient({ defaultOptions: { queries: { retry: false } } })
      }
    >
      <MemoryRouter initialEntries={[entry]}>
        <ThemeProvider>
          <DashboardProvider>
            {page}
          </DashboardProvider>
        </ThemeProvider>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe("Home workspace", () => {
  it("starts a new account's learning checklist at zero in a browser with demo progress", async () => {
    Object.defineProperties(HTMLDialogElement.prototype, {
      showModal: { configurable: true, value(this: HTMLDialogElement) { this.open = true; } },
      close: { configurable: true, value(this: HTMLDialogElement) { this.open = false; } },
    });
    localStorage.setItem("z365.progress.v1", '{"java":[0,1]}');
    localStorage.setItem("z365.progress.v1.account.previous-user", '{"java":[0,1,2]}');
    const mock = new MockAdapter(api, { onNoMatch: "throwException" });
    try {
      mock.onGet("/users/me").reply(200, {
        success: true,
        data: { ...demoProfile, id: "new-user", avatarUrl: null, canEdit: true },
      });
      mount("/learn?resource=java", <LibraryPage section="learn" />);
      await screen.findByText("Your checklist is saved for this account in this browser.");
      expect(screen.getByText("0/4 complete")).toBeTruthy();
      fireEvent.click(screen.getByRole("checkbox", { name: "Collections and generics" }));
      expect(screen.getByText("1/4 complete")).toBeTruthy();
      expect(localStorage.getItem("z365.progress.v1.account.new-user")).toBe('{"java":[0]}');
      expect(localStorage.getItem("z365.progress.v1")).toBe('{"java":[0,1]}');
    } finally {
      cleanup();
      Reflect.deleteProperty(HTMLDialogElement.prototype, "showModal");
      Reflect.deleteProperty(HTMLDialogElement.prototype, "close");
      mock.restore();
    }
  });

  it("filters sample paths and links to the actual resource details", () => {
    mount();
    const paths = screen.getByRole("region", { name: "Find your next step" });
    expect(within(paths).getAllByRole("article")).toHaveLength(4);
    fireEvent.click(screen.getByRole("button", { name: "Agents" }));
    expect(within(paths).getAllByRole("article")).toHaveLength(3);
    expect(
      screen
        .getByRole("link", { name: "Explore Documentation Buddy" })
        .getAttribute("href"),
    ).toBe("/agents?resource=docs-agent&source=demo");
    expect(within(paths).queryByText("Modern React patterns")).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "For you" }));
    expect(
      within(paths).getByRole("heading", { name: "Modern React patterns" }),
    ).toBeTruthy();
    expect(screen.queryByText("1,842")).toBeNull();
    expect(screen.queryByText("18 days")).toBeNull();
  });

  it("starts with an empty plan, preserves checkmarks across reloads, and resets only the local plan", () => {
    const first = mount();
    const checkbox = screen.getByRole("checkbox", {
      name: "Mark Explore a React pattern complete",
    }) as HTMLInputElement;
    expect(checkbox.checked).toBe(false);
    fireEvent.click(checkbox);
    expect(screen.getByRole("status").textContent).toBe(
      "1 of 3 session steps checked off.",
    );
    expect(JSON.parse(localStorage.getItem(HOME_PLAN_STORAGE_KEY)!)).toEqual([
      "learn",
    ]);
    localStorage.setItem("z365.progress.v1", '{"react":[0]}');
    first.unmount();
    mount();
    expect(
      (
        screen.getByRole("checkbox", {
          name: "Mark Explore a React pattern complete",
        }) as HTMLInputElement
      ).checked,
    ).toBe(true);
    fireEvent.click(screen.getByRole("button", { name: "Reset session plan" }));
    expect(screen.getByRole("status").textContent).toBe(
      "0 of 3 session steps checked off.",
    );
    expect(localStorage.getItem("z365.progress.v1")).toBe('{"react":[0]}');
  });

  it("rejects unknown or duplicated stored plan entries and keeps demo profile links explicit", () => {
    localStorage.setItem(
      HOME_PLAN_STORAGE_KEY,
      '["learn","learn","unknown",false]',
    );
    mount();
    expect(screen.getByRole("status").textContent).toBe(
      "1 of 3 session steps checked off.",
    );
    expect(
      screen
        .getByRole("link", { name: "Open your coding profile" })
        .getAttribute("href"),
    ).toBe("/?source=demo");
  });
});
