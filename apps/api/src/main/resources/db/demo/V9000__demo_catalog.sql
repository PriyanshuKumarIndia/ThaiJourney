insert into destination(slug,name,description,image) values
 ('bangkok','Bangkok','Canals, contemporary kitchens and temples above the Chao Phraya.','bangkok'),
 ('pattaya','Pattaya','Coastal gardens and island day trips on the Gulf.','islands'),
 ('phuket','Phuket','Old Town lanes and long beaches on the Andaman coast.','thailand'),
 ('krabi','Krabi','Limestone cliffs, clear water and rail-less island days.','krabi'),
 ('chiang-mai','Chiang Mai','Mountain paths, markets and laid-back northern afternoons.','mountains');
insert into supplier(name) values ('DEMO Lotus Trails'),('DEMO Andaman Shuttle'),('DEMO Northern Welcome');
insert into product(destination_id,supplier_id,slug,title,description,image,type,nights,base_minor,deposit_percent,mode,published,basis,itinerary)
select d.id, (select id from supplier order by name limit 1), p.slug,p.title,p.description,p.image,p.type,p.nights,p.price,p.deposit,p.mode,true,p.basis,
 case when p.type='PACKAGE' then (select jsonb_agg(jsonb_build_object('title',case when n=1 then 'Arrival and check-in' when n=p.nights+1 then 'Breakfast and departure' when n=2 then p.highlight else 'Explore at your own pace' end,'description',case when n=1 then 'Meet your local transfer and settle into your stay.' when n=p.nights+1 then 'Check out and continue to your next destination.' else 'Your exact timing is shown in the confirmed itinerary.' end) order by n) from generate_series(1,p.nights+1) n) else '[]'::jsonb end
from (values
 ('bangkok','bangkok-pattaya-escape','Bangkok & Pattaya Escape','A first taste of Thailand with city temples, street food and a day on the Gulf.','bangkok','PACKAGE',3,1899000,30,'INSTANT','PERSON','Canals and city temples'),
 ('phuket','phuket-island-escape','Phuket Island Escape','Unwind on the Andaman coast with Old Town lanes and a day on the water.','thailand','PACKAGE',4,2499000,30,'INSTANT','PERSON','Phuket Old Town'),
 ('krabi','krabi-phuket-discovery','Krabi & Phuket Discovery','Two spectacular coastlines, limestone cliffs and quiet island mornings.','krabi','PACKAGE',5,3299000,30,'REQUEST','PERSON','Railay beach'),
 ('chiang-mai','northern-thailand','Northern Thailand Slow Days','Explore the old city and the highlands in a relaxed week.','mountains','PACKAGE',6,3799000,25,'REQUEST','PERSON','Old city temples'),
 ('bangkok','thai-first-timer','Thailand First-Timer','From the capital to the Andaman coast in eight days.','bangkok','PACKAGE',7,4799000,30,'INSTANT','PERSON','Markets and riverside walks'),
 ('pattaya','gulf-family-break','Gulf Family Break','Easy-paced beach days and flexible time for families.','islands','PACKAGE',4,2299000,25,'INSTANT','PERSON','Garden and beach afternoon'),
 ('phuket','andaman-for-two','Andaman for Two','A relaxed coastal escape with a sunset boat ride.','thailand','PACKAGE',5,3999000,30,'REQUEST','PERSON','Island lookout and sunset'),
 ('krabi','krabi-short-break','Krabi Short Break','Three nights near the water with time to explore.','krabi','PACKAGE',3,1999000,30,'INSTANT','PERSON','Limestone coast'),
 ('bangkok','canal-trip','Bangkok Canal Ride','Discover riverside neighbourhoods on a small boat.','bangkok','ACTIVITY',0,360000,100,'INSTANT','PERSON',''),
 ('bangkok','street-food','Bangkok Evening Food Walk','Follow a local guide through a night market.','bangkok','ACTIVITY',0,420000,100,'INSTANT','PERSON',''),
 ('phuket','island-day','Phuket Island Day','A full day on the Andaman water.','islands','ACTIVITY',0,590000,100,'REQUEST','PERSON',''),
 ('phuket','old-town','Old Town Walking Tour','Historic streets and Thai cafés.','bangkok','ACTIVITY',0,190000,100,'INSTANT','PERSON',''),
 ('krabi','railay-kayak','Railay Kayaking','Paddle past cliffs and tidal coves.','krabi','ACTIVITY',0,310000,100,'INSTANT','PERSON',''),
 ('krabi','lagoon-walk','Krabi Lagoon Walk','A guided stroll through coastal scenery.','krabi','ACTIVITY',0,180000,100,'REQUEST','PERSON',''),
 ('pattaya','gulf-boat','Gulf Boat Day','An unhurried day off the coast.','islands','ACTIVITY',0,410000,100,'INSTANT','PERSON',''),
 ('pattaya','garden-tour','Coastal Garden Visit','A morning visit to landscaped gardens.','mountains','ACTIVITY',0,130000,100,'INSTANT','PERSON',''),
 ('chiang-mai','cooking-class','Northern Thai Cooking Class','Learn a few northern dishes with your host.','mountains','ACTIVITY',0,320000,100,'REQUEST','PERSON',''),
 ('chiang-mai','hill-walk','Chiang Mai Hill Walk','An easy half-day walk with a local guide.','mountains','ACTIVITY',0,280000,100,'INSTANT','PERSON',''),
 ('bangkok','lotus-court','Lotus Court Bangkok','Fictional demo stay near the river.','bangkok','HOTEL',1,560000,30,'INSTANT','ROOM_NIGHT',''),
 ('bangkok','city-orchid','City Orchid Bangkok','Fictional demo stay with easy city access.','bangkok','HOTEL',1,430000,30,'INSTANT','ROOM_NIGHT',''),
 ('pattaya','gulf-house','Gulf House Pattaya','Fictional demo stay near the Gulf.','islands','HOTEL',1,460000,30,'REQUEST','ROOM_NIGHT',''),
 ('phuket','andaman-house','Andaman House Phuket','Fictional demo coastal stay.','thailand','HOTEL',1,790000,30,'INSTANT','ROOM_NIGHT',''),
 ('krabi','cliff-house','Cliff House Krabi','Fictional demo stay near limestone scenery.','krabi','HOTEL',1,670000,30,'INSTANT','ROOM_NIGHT',''),
 ('chiang-mai','lantern-house','Lantern House Chiang Mai','Fictional demo stay in the old city.','mountains','HOTEL',1,480000,30,'REQUEST','ROOM_NIGHT',''),
 ('bangkok','bkk-city','Bangkok Airport to City','Private airport pickup for up to four guests.','bangkok','TRANSFER',0,230000,100,'INSTANT','VEHICLE',''),
 ('pattaya','bkk-pattaya','Bangkok Airport to Pattaya','Private intercity pickup for up to four guests.','islands','TRANSFER',0,450000,100,'REQUEST','VEHICLE',''),
 ('phuket','hkt-city','Phuket Airport to Old Town','Private airport pickup for up to four guests.','thailand','TRANSFER',0,290000,100,'INSTANT','VEHICLE',''),
 ('krabi','kbx-ao-nang','Krabi Airport to Ao Nang','Private airport pickup for up to four guests.','krabi','TRANSFER',0,260000,100,'INSTANT','VEHICLE',''),
 ('chiang-mai','cnx-city','Chiang Mai Airport to City','Private airport pickup for up to four guests.','mountains','TRANSFER',0,180000,100,'INSTANT','VEHICLE','')
) as p(city,slug,title,description,image,type,nights,price,deposit,mode,basis,highlight)
join destination d on d.slug=p.city;
insert into inventory(product_id,service_date,capacity)
select id,current_date+offset_days,case when slug='krabi-short-break' then 0 else 18 end
from product cross join generate_series(0,365) offset_days where mode='INSTANT';
insert into price_calendar
select id,make_date(extract(year from current_date)::integer,12,20),make_date(extract(year from current_date)::integer+1,1,10),1.20,10 from product;
