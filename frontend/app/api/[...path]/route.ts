import type { NextRequest } from "next/server";

// 본문을 그대로 넘길 수 없는 상태 코드. Response에 본문을 주면 오류가 난다.
const NULL_BODY_STATUSES = new Set([204, 205, 304]);
const FORWARDED_REQUEST_HEADERS = ["content-type", "accept"];

/** 같은 주소의 /api 요청을 백엔드로 그대로 넘긴다. 백엔드 주소는 빌드가 아니라 실행 시점에 읽는다. */
async function forwardToBackend(request: NextRequest): Promise<Response> {
  const backendUrl = process.env.BACKEND_URL ?? "http://localhost:8080";
  const target = new URL(request.nextUrl.pathname + request.nextUrl.search, backendUrl);

  const headers = new Headers();
  for (const name of FORWARDED_REQUEST_HEADERS) {
    const value = request.headers.get(name);
    if (value) headers.set(name, value);
  }
  const body = request.method === "GET" || request.method === "HEAD" ? undefined : await request.arrayBuffer();

  let backendResponse: Response;
  try {
    backendResponse = await fetch(target, {
      method: request.method,
      headers,
      body: body && body.byteLength > 0 ? body : undefined,
      redirect: "manual",
      cache: "no-store",
      // 브라우저가 연결을 끊으면 백엔드 요청도 멈춘다.
      signal: request.signal,
    });
  } catch {
    return Response.json(
      { code: "BACKEND_UNAVAILABLE", message: "백엔드 서버에 연결할 수 없습니다." },
      { status: 502, headers: { "cache-control": "no-store" } },
    );
  }

  const responseHeaders = new Headers({ "cache-control": "no-store" });
  const contentType = backendResponse.headers.get("content-type");
  if (contentType) responseHeaders.set("content-type", contentType);
  return new Response(NULL_BODY_STATUSES.has(backendResponse.status) ? null : backendResponse.body, {
    status: backendResponse.status,
    headers: responseHeaders,
  });
}

export {
  forwardToBackend as GET,
  forwardToBackend as POST,
  forwardToBackend as PUT,
  forwardToBackend as PATCH,
  forwardToBackend as DELETE,
};
