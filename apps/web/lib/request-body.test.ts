import {describe,expect,it} from "vitest";
import {BodyTooLarge,readBoundedBody} from "./request-body";

describe("bounded request parsing",()=>{
  it("preserves encoded bytes at the limit",async()=>{
    const body=await readBoundedBody(new Request("https://example.test",{method:"POST",body:"₹"}),3);
    expect(new TextDecoder().decode(body)).toBe("₹");
  });
  it("rejects an oversized declaration before consuming the request",async()=>{
    const request=new Request("https://example.test",{method:"POST",body:"x",headers:{"content-length":"8"}});
    await expect(readBoundedBody(request,4)).rejects.toBeInstanceOf(BodyTooLarge);
    expect(request.bodyUsed).toBe(false);
  });
  it("rejects oversized input even when length is missing",async()=>{
    const request=new Request("https://example.test",{method:"POST",body:"12345"});
    await expect(readBoundedBody(request,4)).rejects.toBeInstanceOf(BodyTooLarge);
  });
});
