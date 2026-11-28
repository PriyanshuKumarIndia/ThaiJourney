import type { Metadata } from "next";
import Link from "next/link";
import {Compass, Menu, UserRound} from "lucide-react";
import "./style.css";

const brand=process.env.NEXT_PUBLIC_BRAND || "ThaiJourney";
export const metadata: Metadata={title:{default:brand+" | Thailand travel, made personal",template:"%s | "+brand},
  description:"Explore demo Thailand holidays, stays, activities and transfers for Indian travellers."};
const links=[["Destinations","/destinations/thailand"],["Packages","/packages"],["Hotels","/hotels"],["Activities","/activities"],["Transfers","/transfers"]];

export default function Layout({children}:{children:React.ReactNode}) {
  return <html lang="en-IN"><body>
    <a className="skip" href="#main">Skip to content</a>
    <div className="utility"><div className="container"><span>Thailand holidays for Indian travellers</span><span>INR ₹ <i/> Demo storefront</span></div></div>
    <header className="site-header"><div className="container navbar">
      <Link className="brand" href="/"><Compass aria-hidden="true" size={27}/>{brand}<span>.</span></Link>
      <nav aria-label="Main navigation">{links.map(([label,href])=><Link href={href} key={href}>{label}</Link>)}</nav>
      <div className="header-actions"><Link href="/account" className="account-link"><UserRound size={18}/> Account</Link><Link href="/custom-trip" className="button small">Plan my trip</Link></div>
      <details className="mobile-menu"><summary aria-label="Open menu"><Menu/></summary><nav aria-label="Mobile navigation">{[...links,["Account","/account"],["Plan my trip","/custom-trip"]].map(([label,href])=><Link href={href} key={href}>{label}</Link>)}</nav></details>
    </div></header>
    <main id="main">{children}</main>
    <footer><div className="container"><div className="footer-grid"><div><Link href="/" className="brand"><Compass size={25}/>{brand}<span>.</span></Link><p>Thoughtfully planned Thailand journeys, with time to make them your own.</p></div>
      <div><h2>Explore</h2>{links.map(([label,href])=><Link href={href} key={href}>{label}</Link>)}</div>
      <div><h2>Plan your trip</h2><Link href="/custom-trip">Custom trips</Link><Link href="/contact">Contact</Link><Link href="/faq">FAQs</Link><Link href="/about">About</Link></div>
      <div><h2>Travel information</h2><Link href="/terms">Terms</Link><Link href="/privacy">Privacy</Link><Link href="/cancellation">Cancellation</Link><Link href="/payment-policy">Payment policy</Link></div>
    </div><div className="footer-bottom">© {brand} · Demonstration platform. No live bookings. <Link href="/image-credits">Image credits</Link></div></div></footer>
  </body></html>;
}
