import type { MetadataRoute } from "next";
import {Destination,Product,productHref,read} from "../lib/api";
import {webOrigin} from "../lib/session";
export const dynamic="force-dynamic";
export default async function sitemap():Promise<MetadataRoute.Sitemap>{
  const [destinations,products]=await Promise.all([read<Destination[]>("/destinations").catch(()=>[]),read<Product[]>("/products?size=100").catch(()=>[])]);
  return ["/","/destinations/thailand","/packages","/activities","/hotels","/transfers","/about","/faq","/custom-trip",
    ...destinations.map(item=>"/destinations/"+item.slug),...products.map(productHref)].map(path=>({url:webOrigin()+path}));
}
