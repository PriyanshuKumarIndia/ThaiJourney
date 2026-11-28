import Link from "next/link";
import {notFound} from "next/navigation";
import type {Metadata} from "next";
import {CalendarDays, Check, Clock3, MapPin, ShieldCheck} from "lucide-react";
import {AcceptOffer,Builder,Cancellation,EnquiryForm,Milestone,Payments} from "../../components/commerce";
import {Row,StaffActions} from "../../components/staff";
import {cities,DestinationCards,destinationImage,EnquiryBanner,Faq,Hero,ProductCards,productImage,SearchBar,Services} from "../../components/store";
import {ApiError,Booking,Destination,label,money,Product,Quote,read} from "../../lib/api";
import {session,webOrigin} from "../../lib/session";

type Props={params:Promise<{slug?:string[]}>;searchParams:Promise<Record<string,string|string[]|undefined>>};
const categories:Record<string,string>={packages:"Thailand holiday packages",activities:"Things to do in Thailand",hotels:"Thailand hotels",transfers:"Thailand transfers",search:"Find your Thailand trip"};
const policies:Record<string,[string,string]> = {
  terms:["Demo terms","ThaiJourney is a demonstration. Package inclusions are described on each trip page. Flights and visas are excluded. Commercial terms require approval."],
  privacy:["Draft privacy notice","Demo forms store your contact details and travel preferences so the demo team can respond. Use fictional details. Do not submit payment card, passport or other sensitive data."],
  cancellation:["Demo cancellation policy","Request cancellation from your booking. Staff review requests and can refund verified demo payments. Commercial cancellation fees and timelines require approval."],
  "payment-policy":["Demo payment policy","Eligible trips can be reserved with a deposit. The payment schedule shows the balance and due date. Demo payments do not charge real money."],
  about:["About ThaiJourney","A demonstration storefront for Indian travellers exploring Thailand. Browse flexible holidays, local activities, stays and transfers."]
};
const privateSections=new Set(["account","admin","operations","checkout","payment","booking-confirmation"]);
const staffTabs=[["Dashboard","dashboard"],["Destinations","destinations"],["Products","products"],["Suppliers","suppliers"],["Pricing","pricing"],["Supplier rates","supplier-rates"],["Exchange rates","exchange-rates"],["Inventory","inventory"],["Enquiries","enquiries"],["Quotes","quotes"],["Bookings","bookings"],["Pickups","pickups"],["Payments","payments"],["Refunds","refunds"],["Audit","audit"]];
export async function generateMetadata({params}:Props):Promise<Metadata>{
  const [section,item]= (await params).slug||[];
  if(!section)return {alternates:{canonical:webOrigin()+"/"}};
  if(privateSections.has(section))return {robots:{index:false,follow:false}};
  const title=item?label(item.replaceAll("-"," ")):categories[section]||policies[section]?.[0]||label(section.replaceAll("-"," "));
  return {title,alternates:{canonical:webOrigin()+"/"+[section,item].filter(Boolean).join("/")}};
}
function Section({title,kicker,description,href,cta,children}:{title:string;kicker?:string;description?:string;href?:string;cta?:string;children:React.ReactNode}){
  return <section className="container section"><div className="section-heading"><div>{kicker&&<span className="eyebrow">{kicker}</span>}<h2>{title}</h2>{description&&<p>{description}</p>}</div>
    {href&&<Link className="button outline small" href={href}>{cta}</Link>}</div>{children}</section>;
}
const SignIn=({path}:{path:string})=><div className="panel empty"><h1>Sign in to continue</h1><p>Access your quotes, bookings and payments.</p><Link className="button" href={"/auth/login?next="+encodeURIComponent(path)}>Sign in</Link></div>;
const statusMessage=({status}:Booking)=>status==="CONFIRMED"?"Your demo trip is confirmed":status==="EXPIRED"?"Your reservation expired":"Your booking";
function PageTop({title,children}:{title:string;children?:React.ReactNode}){return <div className="page-top"><div className="container"><h1>{title}</h1>{children}</div></div>;}
function Trail({tail,href,title}:{tail:string;href?:string;title?:string}){return <nav aria-label="Breadcrumb" className="trail"><Link href="/">Home</Link><span>/</span>{href&&<><Link href={href}>{title}</Link><span>/</span></>}<span>{tail}</span></nav>;}

async function publicPage(section:string|undefined,item:string|undefined,filters:Record<string,string|undefined>){
  if(!section){
    const [destinations,products]=await Promise.all([read<Destination[]>("/destinations"),read<Product[]>("/packages")]);
    const featured=["bangkok-pattaya-escape","phuket-island-escape","krabi-phuket-discovery"].map(slug=>products.find(p=>p.slug===slug)).filter((p):p is Product=>!!p);
    return <>
      <Hero home title="Thailand, on your terms." subtitle="Island days, city lights and everything in between. Find a Thailand holiday that feels like you."/>
      <div className="quick-strip"><div className="container"><span><MapPin size={18}/> 5 Thailand destinations</span><span><CalendarDays size={18}/> Dated trip quotes</span><span><ShieldCheck size={18}/> Deposit options on eligible trips</span></div></div>
      <Section kicker="FIND YOUR KIND OF THAILAND" title="Where would you like to go?" description="From Bangkok’s backstreets to the Andaman coast." href="/destinations/thailand" cta="All destinations">
        <DestinationCards items={cities.map(c=>destinations.find(d=>d.slug===c.slug)).filter((d):d is Destination=>!!d)}/>
      </Section>
      <div className="tinted"><Section kicker="THAILAND HOLIDAYS" title="Featured holiday packages" description="A few places to start planning your Thailand trip." href="/packages" cta="All packages"><ProductCards items={featured}/></Section></div>
      <Section title="Build the rest of your trip"><Services/></Section>
      <Section title="How booking works"><div className="service-grid booking-steps"><div><MapPin/><h3>Choose your trip</h3><p>Start with a destination, a travel date and your group size.</p></div><div><CalendarDays/><h3>Review your quote</h3><p>See the trip total and payment schedule. We check with the supplier for on-request trips.</p></div><div><ShieldCheck/><h3>Reserve your dates</h3><p>Pay the amount due and find your confirmation in your account.</p></div></div></Section>
      <div className="tinted"><Section title="Frequently asked questions"><Faq/></Section></div>
      <div className="container section"><EnquiryBanner/></div>
    </>;
  }
  if(section==="destinations"&&(item===undefined||item==="thailand")){
    const [destinations,products]=await Promise.all([read<Destination[]>("/destinations"),read<Product[]>("/packages")]);
    return <><Hero title="Explore Thailand" subtitle="Choose a city, then discover holidays that start there."/><Section title="Thailand destinations"><DestinationCards items={destinations}/></Section><Section title="Thailand holiday packages"><ProductCards items={products}/></Section><Section title="More ways to explore"><Services/></Section><Section title="Thailand travel FAQs"><Faq/></Section><div className="container section"><EnquiryBanner/></div></>;
  }
  if(section==="destinations"&&item){
    const [dest,products]=await Promise.all([read<Destination>("/destinations/"+item),read<Product[]>("/packages?city="+encodeURIComponent(item))]);
    return <><div className="container"><Trail tail={dest.name} href="/destinations/thailand" title="Destinations"/></div><Hero image={destinationImage(dest.slug,dest.image)} title={dest.name+" holidays"} subtitle={dest.description}/>
      <Section title={"Packages in "+dest.name}><SearchBar compact initial={{city:dest.slug,type:"PACKAGE"}}/><ProductCards items={products}/></Section>
      <Section title="More ways to explore"><Services/></Section><Section title="Travel FAQs"><Faq/></Section><div className="container section"><EnquiryBanner/></div></>;
  }
  if(section in categories && !item){
    const query=new URLSearchParams();
    for(const field of ["city","date","travellers","type","q","maxNights","page"]){
      const value=filters[field];if(value)query.set(field,value);
    }
    if(section!=="search")query.delete("type");
    if(filters.budget && /^\d{1,8}$/.test(filters.budget))query.set("budget",String(Number(filters.budget)*100));
    query.set("size","12");
    const items=await read<Product[]>("/"+(section==="search"?"products":section)+"?"+query);
    const page=Number(filters.page)||0;
    const next=(offset:number)=>"/"+section+"?"+new URLSearchParams(Object.entries({...filters,page:String(page+offset)}).filter(([,v])=>v!==undefined) as [string,string][]).toString();
    const defaultType=({packages:"PACKAGE",hotels:"HOTEL",activities:"ACTIVITY",transfers:"TRANSFER"} as Record<string,string>)[section];
    return <><PageTop title={categories[section]}><p>Explore demo options and check dated availability before booking.</p></PageTop>
      <section className="container section"><SearchBar compact initial={{...Object.fromEntries(Object.entries(filters).filter(([,v])=>v!==undefined)),type:filters.type||defaultType}}/><ProductCards items={items}/>
        <div className="pagination">{page>0&&<Link className="button outline" href={next(-1)}>Previous page</Link>}{items.length===12&&<Link className="button outline" href={next(1)}>Next page</Link>}</div></section></>;
  }
  if(item&&["packages","hotels","activities","transfers"].includes(section)){
    const [p,user]=await Promise.all([read<Product>("/"+(section==="transfers"?"products":section)+"/"+item),session()]);
    if(section==="transfers"&&p.type!=="TRANSFER")notFound();
    const days=JSON.parse(p.itinerary) as {title:string;description:string}[];
    return <><div className="container"><Trail tail={p.title} href={"/"+section} title={label(section)}/></div>
      <Hero title={p.title} subtitle={p.description} image={productImage(p)}/>
      <section className="container section detail-grid"><div>
        <div className="mini"><span><MapPin size={17}/>{p.city_name}</span>{p.nights>0&&<span><Clock3 size={17}/>{p.nights} nights</span>}<span>{p.mode==="INSTANT"?"Instant demo inventory":"Supplier confirmation required"}</span></div>
        <h2>Trip overview</h2><p>{p.description}</p>
        {days.length>0&&<><h2>Day-by-day itinerary</h2><div className="faq">{days.map((day,i)=><details key={i}><summary>Day {i+1} · {day.title}<span aria-hidden="true">+</span></summary><p>{day.description}</p></details>)}</div></>}
        <h2>What to know</h2><ul className="checklist"><li><Check size={18}/> {p.type==="PACKAGE"?"Stay and local arrangements as described in the itinerary.":"The service listed in your confirmed quote."}</li><li><Check size={18}/> {p.mode==="REQUEST"?"Staff verify availability before issuing your offer.":"Reserve from allocated demo inventory."}</li><li>Flights, visas and expenses outside the agreed itinerary are excluded.</li></ul>
        <p><Link href="/cancellation">Read the demo cancellation policy</Link></p>
      </div><Builder p={p} signedIn={!!user} email={user?.email||""} returnTo={"/"+section+"/"+item}/></section></>;
  }
  if(section==="custom-trip"||section==="contact"){
    const user=await session();
    return <><PageTop title={section==="contact"?"Contact ThaiJourney":"Plan a custom Thailand trip"}><p>Tell us where you’d like to go and what would make the trip yours.</p></PageTop>
      <section className="container section narrow fields">{!user&&<p><Link href={"/auth/login?next=/"+section}>Sign in</Link> before submitting if you want to receive a trip offer in your account.</p>}<EnquiryForm email={user?.email}/></section></>;
  }
  if(section==="faq")return <><PageTop title="Frequently asked questions"/><section className="container section narrow"><Faq/></section></>;
  if(section==="image-credits")return <><PageTop title="Image credits"/><section className="container section narrow fields">
    <p><a href="https://commons.wikimedia.org/wiki/File:Phuket_Aerial.jpg">Phuket Aerial</a> by Bennypc, thumbnail under <a href="https://creativecommons.org/licenses/by-sa/4.0/">CC BY-SA 4.0</a>.</p>
    <p><a href="https://commons.wikimedia.org/wiki/File:Pattaya_beach_from_view_point.jpg">Pattaya beach from view point</a> by Sergey S. Dukachev, thumbnail under <a href="https://creativecommons.org/licenses/by-sa/3.0/">CC BY-SA 3.0</a>.</p>
    <p>Other illustrative photos are from <a href="https://unsplash.com/license">Unsplash</a>.</p></section></>;
  const policy=policies[section];
  if(policy)return <><PageTop title={policy[0]}/><section className="container section narrow"><p>{policy[1]}</p></section></>;
  notFound();
}

async function privatePage(parts:string[],path:string){
  const user=await session();
  if(!user) return <section className="container section narrow"><SignIn path={path}/></section>;
  const [section,item,id]=parts;
  if(section==="admin"||section==="operations"){
    const alias:Record<string,string>={packages:"products",hotels:"products",activities:"products",transfers:"products",content:"products",confirmations:"quotes",vouchers:"bookings"};
    const tab=alias[item]||item||"dashboard";
    if(!staffTabs.some(([,key])=>key===tab))notFound();
    const token=user.token;
    let contents:React.ReactNode;
    if(tab==="dashboard"){
      const stats=await read<Record<string,number>>("/admin/dashboard",token);
      contents=<div className="stats">{Object.entries(stats).map(([k,v])=><article className="panel" key={k}><strong>{v}</strong><p>{label(k)}</p></article>)}</div>;
    }else if(tab==="refunds"){
      const {requests,payments}=await read<{requests:Row[];payments:Row[]}>("/admin/refunds",token);
      contents=<StaffActions section={tab} requests={requests} rows={payments}/>;
    }else{
      const rows=await read<Row[]>("/admin/"+tab,token);
      const [products,suppliers]=await Promise.all([["inventory","pricing","supplier-rates","enquiries"].includes(tab)?read<Row[]>("/admin/products",token).catch(()=>[]):[],tab==="products"?read<Row[]>("/admin/suppliers",token).catch(()=>[]):[]]);
      contents=<StaffActions section={tab} rows={rows} products={products} suppliers={suppliers}/>;
    }
    return <><PageTop title="ThaiJourney staff workspace"/><section className="container section staff-layout">
      <nav aria-label="Staff tools">{staffTabs.map(([name,key])=><Link aria-current={key===tab?"page":undefined} href={"/admin/"+key} key={key}>{name}</Link>)}</nav>
      <div><h2>{label(tab.replaceAll("-"," "))}</h2>{contents}</div></section></>;
  }
  if(section==="account" && (!item||item==="profile"||(item==="bookings"&&!id))){
    const bookView=item==="bookings";
    const quotes=bookView?await read<(Quote&{travellers:number})[]>("/quotes",user.token):[];
    const bookings=bookView?await read<Booking[]>("/bookings",user.token):[];
    return <><PageTop title={bookView?"My bookings and quotes":item==="profile"?"My profile":"My account"}/>
      <section className="container section account-zone"><nav className="account-nav"><Link href="/account/bookings">Bookings and quotes</Link><Link href="/account/profile">Profile</Link>
        {user.roles.some(r=>["ADMIN","OPERATIONS_MANAGER","SUPPORT_AGENT","FINANCE_MANAGER","CONTENT_EDITOR"].includes(r))&&<Link href="/admin/dashboard">Staff workspace</Link>}
        <form action="/auth/logout" method="post"><button className="button outline small">Sign out</button></form></nav>
        {!bookView?<div className="panel"><h2>{user.name}</h2><p>{user.email}</p><Link href="/account/bookings">Manage bookings</Link></div>:<>
          <h2>Bookings</h2>{bookings.length===0&&<p>You haven’t placed a booking yet.</p>}{bookings.map(b=><div key={b.id} className="panel account-card"><div><h3>{b.title}</h3><p>{b.reference} · {label(b.status)} · {label(b.financial_status)}</p></div><Link className="button outline small" href={"/account/bookings/"+b.id}>View booking</Link></div>)}
          <h2>Quotes</h2>{quotes.length===0&&<p>You haven’t requested a quote yet.</p>}{quotes.map(q=><article key={q.id} className="panel account-card quote-card"><h3>{q.title}</h3><p>{label(q.status)} · {money(q.total_minor)}{["OFFERED","ACCEPTED"].includes(q.status)&&` · Expires ${new Date(q.expires_at).toLocaleString("en-IN")}`}</p><AcceptOffer quote={q} email={user.email} people={q.travellers}/></article>)}</>}
      </section></>;
  }
  if(section==="payment"&&item==="result") return <><PageTop title="Payment result"/><section className="container section narrow"><p>Check your booking for the payment status recorded by the server.</p><Link className="button" href="/account/bookings">My bookings</Link></section></>;
  const bId=section==="account"&&item==="bookings"?id:(section==="checkout"||section==="booking-confirmation")?item:null;
  if(!bId||!/^[0-9a-f-]{36}$/i.test(bId))notFound();
  const [booking,schedule]=await Promise.all([read<Booking>("/bookings/"+bId,user.token),read<Milestone[]>("/bookings/"+bId+"/payment-schedule",user.token)]);
  return <><PageTop title={section==="checkout"?"Checkout":statusMessage(booking)}><p>{booking.reference} · {booking.title}</p></PageTop>
    <section className="container section detail-grid"><div className="fields"><article className="panel"><h2>Trip summary</h2><dl className="data">
      <dt>Travel dates</dt><dd>{booking.travel_start} to {booking.travel_end}</dd><dt>Booking</dt><dd>{label(booking.status)}</dd><dt>Supplier</dt><dd>{label(booking.supplier_status)}</dd>
      <dt>Payment</dt><dd>{label(booking.financial_status)}</dd><dt>Total</dt><dd>{money(booking.total_minor)}</dd></dl>
      {booking.hold_expires_at&&booking.status==="PENDING_PAYMENT"&&<p>Reservation expires {new Date(booking.hold_expires_at).toLocaleString("en-IN")}.</p>}
      {booking.status==="CONFIRMED"&&<a className="button outline" href={"/api/v1/bookings/"+bId+"/vouchers"}>Download demo voucher</a>}
    </article>{["PENDING_PAYMENT","CONFIRMED"].includes(booking.status)&&<Cancellation id={bId}/>}<Link href="/account/bookings">My bookings</Link></div><Payments booking={booking} schedule={schedule}/></section></>;
}
export default async function Page({params,searchParams}:Props){
  const parts=(await params).slug||[];
  const [section,item]=parts;
  if(parts.length>3||(!privateSections.has(section)&&parts.length>2))notFound();
  const input=await searchParams;
  const filters=Object.fromEntries(Object.entries(input).map(([k,v])=>[k,typeof v==="string"?v:undefined]));
  try{
    return privateSections.has(section)?await privatePage(parts,"/"+parts.join("/")):await publicPage(section,item,filters);
  }catch(e){
    if(e instanceof ApiError){
      if(e.status===404)notFound();
      return <section className="container section narrow"><div className="panel empty"><h1>{e.status===403?"Access denied":e.status===400?"Check your search filters":"Trip service unavailable"}</h1><p>{e.status===403?"Your account does not have access to this area.":"Try again or return to the storefront."}</p><Link className="button" href="/">Return home</Link></div></section>;
    }
    if(e instanceof TypeError)return <section className="container section narrow"><h1>Trip service unavailable</h1><p>Please try again shortly.</p></section>;
    throw e;
  }
}
