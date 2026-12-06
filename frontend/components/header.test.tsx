import { act, cleanup, render, screen } from "@testing-library/react";
import { renderToString } from "react-dom/server";
import { afterEach, describe, expect, it, vi } from "vitest";
import { Header } from "@/components/header";

const at = vi.hoisted(() => ({ path: "/" }));
vi.mock("next/navigation", () => ({ usePathname: () => at.path }));

afterEach(() => {
  at.path = "/";
  cleanup();
  localStorage.clear();
});

describe("Header", () => {
  it("offers log in and sign up to a visitor", () => {
    render(<Header />);
    expect(screen.getByRole("link", { name: "Log in" })).toBeTruthy();
    expect(screen.queryByRole("link", { name: "Dashboard" })).toBeNull();
  });

  it("doesn't offer the page you're already on", () => {
    at.path = "/login";
    render(<Header />);
    expect(screen.queryByRole("link", { name: "Log in" })).toBeNull();
    expect(screen.getByRole("link", { name: "Sign up" })).toBeTruthy();
    cleanup();
    at.path = "/register";
    render(<Header />);
    expect(screen.queryByRole("link", { name: "Sign up" })).toBeNull();
    expect(screen.getByRole("link", { name: "Log in" })).toBeTruthy();
  });

  it("offers the dashboard to someone logged in", () => {
    localStorage.setItem("authToken", "token");
    render(<Header />);
    expect(screen.getByRole("link", { name: "Dashboard" })).toBeTruthy();
    expect(screen.queryByRole("link", { name: "Log in" })).toBeNull();
  });

  it("follows a log out in another tab", () => {
    localStorage.setItem("authToken", "token");
    render(<Header />);
    act(() => {
      localStorage.clear();
      window.dispatchEvent(new StorageEvent("storage"));
    });
    expect(screen.getByRole("link", { name: "Log in" })).toBeTruthy();
  });

  it("renders the visitor's version on the server, where there is no login to read", () => {
    localStorage.setItem("authToken", "token");
    expect(renderToString(<Header />)).toContain("Log in");
  });
});
