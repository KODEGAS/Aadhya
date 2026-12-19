export const previewCookieName = "ADHYA_DEMO";
export const workspaceCookieName = "ADHYA_SESSION";

export function validSessionCookie(value: string | undefined): value is string {
  return !!value && /^[A-Za-z0-9_=-]{16,120}$/.test(value);
}

export function localPreview(headers: Pick<Headers, "get">) {
  const key = process.env["ADHYA_PREVIEW_GATEWAY_KEY"];
  if (
    process.env.NODE_ENV !== "development" ||
    !key ||
    key.length < 32 ||
    key === process.env["ADHYA_GATEWAY_KEY"]
  )
    return null;

  const web = URL.parse(process.env["ADHYA_WEB_ORIGIN"] ?? "http://localhost:3000");
  const iam = URL.parse(process.env["ADHYA_PREVIEW_IAM_URL"] ?? "http://127.0.0.1:8081");
  const api = URL.parse(process.env["ADHYA_PREVIEW_API_URL"] ?? "http://127.0.0.1:8080");
  const workspaceIam = URL.parse(process.env["ADHYA_IAM_URL"] ?? "http://127.0.0.1:8081");
  const workspaceClinical = URL.parse(process.env["ADHYA_CLINICAL_URL"] ?? "http://127.0.0.1:8082");
  const workspaceOps = URL.parse(process.env["ADHYA_CARE_OPS_URL"] ?? "http://127.0.0.1:8083");
  if (
    !web ||
    !iam ||
    !api ||
    !workspaceIam ||
    !workspaceClinical ||
    !workspaceOps ||
    ![web, iam, api].every(
      (url) =>
        url.protocol === "http:" &&
        ["localhost", "127.0.0.1"].includes(url.hostname) &&
        !url.username &&
        !url.password,
    ) ||
    // Compare ports so the two loopback host aliases cannot point to the same service.
    iam.port === workspaceIam.port ||
    iam.port === workspaceClinical.port ||
    iam.port === workspaceOps.port ||
    api.port === workspaceClinical.port ||
    api.port === workspaceOps.port ||
    api.port === workspaceIam.port
  )
    return null;

  const port = web.port ? `:${web.port}` : "";
  const host = headers.get("host");
  if (host !== `localhost${port}` && host !== `127.0.0.1${port}`) return null;
  return { key, iam, api, origin: `http://${host}` };
}
