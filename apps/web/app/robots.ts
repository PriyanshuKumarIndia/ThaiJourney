import type { MetadataRoute } from "next";
import {webOrigin} from "../lib/session";
export default function robots():MetadataRoute.Robots{
  return {rules:{userAgent:"*",allow:"/",disallow:["/admin","/operations","/account","/checkout","/booking-confirmation","/payment","/api","/auth"]},sitemap:webOrigin()+"/sitemap.xml"};
}
