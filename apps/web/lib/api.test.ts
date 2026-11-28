import {describe,expect,it} from "vitest";
import {label,money,productHref,type Product} from "./api";

describe("storefront formatting",()=>{
  it("formats INR minor units with Indian grouping",()=>{
    expect(money(12345678)).toBe("₹1,23,456.78");
    expect(money(1500000)).toBe("₹15,000");
  });
  it("formats the separate lifecycle statuses",()=>{
    expect(label("PARTIALLY_PAID")).toBe("Partially paid");
  });
  it("routes services to the corresponding detail pages",()=>{
    expect(productHref({type:"TRANSFER",slug:"airport"} as Product)).toBe("/transfers/airport");
    expect(productHref({type:"HOTEL",slug:"river"} as Product)).toBe("/hotels/river");
  });
});
