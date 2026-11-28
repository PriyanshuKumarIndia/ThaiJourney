import Image from "next/image";
import Link from "next/link";
import {CalendarDays, CarFront, Clock3, Compass, Hotel, MapPin, Search, Ship, UsersRound} from "lucide-react";
import {Destination, money, Product, productHref} from "../lib/api";

export const cities:Destination[]=[
  {slug:"bangkok",name:"Bangkok",description:"Temples & city life",image:"bangkok"},
  {slug:"phuket",name:"Phuket",description:"Island escapes",image:"phuket"},
  {slug:"krabi",name:"Krabi",description:"Limestone coast",image:"krabi"},
  {slug:"pattaya",name:"Pattaya",description:"Beach days",image:"pattaya"},
  {slug:"chiang-mai",name:"Chiang Mai",description:"Northern culture",image:"mountains"}
];
export const destinationImage=(slug:string,defaultImage:string)=>cities.find(city=>city.slug===slug)?.image||defaultImage;
export const productImage=(product:Product)=>product.city==="phuket"&&product.image==="thailand"?"phuket":
  product.city==="pattaya"&&product.image==="islands"?"pattaya":product.image;
export const faqs=[
  ["Are flights or visas included?","Flights and visa services are excluded. The trip page shows what is included in the land arrangements."],
  ["Can I book with a deposit?","Eligible trips offer a deposit and a balance. Your dated quote shows the exact amounts before you book."],
  ["How do on-request trips work?","Send your travel dates and group size. The team checks with the supplier and can issue an offer for you to review."],
  ["Can I book a custom Thailand trip?","Yes. Share your preferred cities, dates and budget using the custom trip form."]
];
const typeLabels={PACKAGE:"Holiday packages",HOTEL:"Hotels",ACTIVITY:"Activities",TRANSFER:"Transfers"};
const basisLabels={PERSON:"person",ROOM_NIGHT:"room / night",VEHICLE:"vehicle"};
export function SearchBar({compact=false,initial}:{compact?:boolean;initial?:Record<string,string>}){
  return <form className={compact?"search-layout compact":"search-layout"} action="/search">
    <label><MapPin size={19}/><span>Destination<select aria-label="Destination" name="city" defaultValue={initial?.city||""}><option value="">All destinations</option>{cities.map(city=><option key={city.slug} value={city.slug}>{city.name}</option>)}</select></span></label>
    <label><CalendarDays size={19}/><span>Travel date<input aria-label="Travel date" type="date" name="date" defaultValue={initial?.date}/></span></label>
    <label><UsersRound size={19}/><span>Travellers<select aria-label="Travellers" name="travellers" defaultValue={initial?.travellers||"2"}>{Array.from({length:20},(_,i)=><option key={i+1} value={i+1}>{i+1} {i===0?"traveller":"travellers"}</option>)}</select></span></label>
    {compact&&<><label><Compass size={19}/><span>Trip type<select name="type" defaultValue={initial?.type||""}><option value="">All types</option>{Object.entries(typeLabels).map(([key,value])=><option key={key} value={key}>{value}</option>)}</select></span></label>
    <label><Clock3 size={19}/><span>Max nights<input name="maxNights" type="number" min="0" max="30" placeholder="Any duration" defaultValue={initial?.maxNights}/></span></label>
    <label><span>Max starting price (₹)<input name="budget" type="number" min="0" max="10000000" placeholder="Any budget" defaultValue={initial?.budget}/></span></label>
    <label><Search size={19}/><span>Keywords<input name="q" placeholder="Search trips" defaultValue={initial?.q}/></span></label></>}
    <button className="button" type="submit"><Search size={17}/> Search trips</button>
  </form>;
}
export function Hero({title,subtitle,image="thailand",home=false}:{title:string;subtitle:string;image?:string;home?:boolean}){
  return <section className={home?"hero home-hero":"hero sub-hero"}>
    <Image src={`/images/${image}.jpg`} alt="" fill priority sizes="100vw"/>
    <div className="hero-overlay"/>
    <div className="container hero-content">
      {home&&<span className="hero-eyebrow"><MapPin size={14}/> EXPLORE THAILAND</span>}
      <h1>{home?<>Thailand, on<br/> <em>your terms.</em></>:title}</h1><p>{subtitle}</p>
      {home&&<SearchBar/>}
    </div>
  </section>;
}
export function DestinationCards({items}:{items:Destination[]}){
  return <div className="dest-grid">{items.map(d=><Link className="dest-card" key={d.slug} href={"/destinations/"+d.slug}>
    <Image src={`/images/${destinationImage(d.slug,d.image)}.jpg`} alt="" fill sizes="(max-width:640px) 50vw, 20vw"/>
    <div><h3>{d.name}</h3><span>{cities.find(c=>c.slug===d.slug)?.description||d.description}</span></div>
  </Link>)}</div>;
}
export function ProductCards({items}:{items:Product[]}){
  if(!items.length)return <div className="empty"><Compass/><h3>No trips match these filters</h3><p>Try a different destination, date or budget.</p><Link className="button outline" href="/packages">Browse all packages</Link></div>;
  return <div className="product-grid">{items.map(p=><article className="product-card" key={p.id}>
    <Link className="product-image" href={productHref(p)} tabIndex={-1} aria-hidden="true"><Image src={`/images/${productImage(p)}.jpg`} alt="" fill sizes="(max-width:640px) 100vw, (max-width:1000px) 50vw, 33vw"/>
      <span className={p.mode==="REQUEST"?"badge request":"badge"}>{p.mode==="REQUEST"?"On request":"Instant · demo"}</span></Link>
    <div className="product-body">
      <div className="mini"><span><MapPin size={15}/>{p.city_name}</span>{p.nights>0&&<span><Clock3 size={15}/>{p.nights} nights {p.type==="PACKAGE"&&`/ ${p.nights+1} days`}</span>}</div>
      <h3>{p.title}</h3><p>{p.description}</p>
      <div className="product-bottom"><div><span>From</span><strong>{money(p.base_minor)}</strong><small> / {basisLabels[p.basis]}</small></div><Link href={productHref(p)} className="button outline small">View details<span className="sr"> for {p.title}</span></Link></div>
    </div>
  </article>)}</div>;
}
export function Services(){
  return <div className="service-grid">{[
    ["Activities","Temple walks, island days and time on the water.","/activities",Ship],
    ["Hotels","Browse demo stays by destination.","/hotels",Hotel],
    ["Transfers","Plan airport pickups and journeys between cities.","/transfers",CarFront]
  ].map(([title,description,href,Icon])=>{const I=Icon as typeof Ship;return <Link href={href as string} key={href as string}><I/><h3>{title as string}</h3><p>{description as string}</p></Link>;})}</div>;
}
export function Faq(){return <div className="faq">{faqs.map(([q,a])=><details key={q}><summary>{q}<span aria-hidden="true">+</span></summary><p>{a}</p></details>)}</div>;}
export function EnquiryBanner(){return <div className="enquiry-banner"><div><h2>Make it your Thailand</h2><p>Tell us how you like to travel. We’ll help you put the pieces together.</p></div><Link className="button" href="/custom-trip">Plan a custom trip</Link></div>;}
