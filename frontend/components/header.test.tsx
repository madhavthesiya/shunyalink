import { act, cleanup, render, screen } from "@testing-library/react";
import { renderToString } from "react-dom/server";
import { afterEach, describe, expect, it } from "vitest";
import { Header } from "@/components/header";

afterEach(() => {
  cleanup();
  localStorage.clear();
});

describe("Header", () => {
  it("offers log in and sign up to a visitor", () => {
    render(<Header />);
    expect(screen.getByRole("link", { name: "Log in" })).toBeTruthy();
    expect(screen.queryByRole("link", { name: "Dashboard" })).toBeNull();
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
