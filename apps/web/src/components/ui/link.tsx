import {
  Link as RouterLink,
  useLocation,
  type LinkProps,
} from "react-router-dom";

/** Preserve the existing view components while using React Router navigation. */
export default function Link({
  href,
  ...props
}: Omit<LinkProps, "to"> & { href: string }) {
  const location = useLocation();
  const source = new URLSearchParams(location.search).get("source");
  const isDemo = source === "demo" || location.pathname === "/preview";
  let destination = href;
  const workspaceTarget =
    /^\/(?:home|profile|learn|practice|projects|labs|agents)?(?:\?|#|$)/.test(
      href,
    );
  if (isDemo && workspaceTarget) {
    const url = new URL(href, "https://z365.local");
    if (!url.searchParams.has("source")) url.searchParams.set("source", "demo");
    destination = `${url.pathname}${url.search}${url.hash}`;
  } else if (href === "/" && location.pathname.startsWith("/u/")) {
    destination = `${location.pathname}?source=api`;
  }
  return <RouterLink to={destination} {...props} />;
}
