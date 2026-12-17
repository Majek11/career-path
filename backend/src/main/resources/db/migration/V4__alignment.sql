-- Three-valued tests. NULL denotes insufficient evidence.
create function overlap_terms(wanted text, actual text) returns boolean
language sql immutable as $$
 with terms as (select lower(trim(x)) term from unnest(string_to_array(wanted,',')) x where trim(x)<>''),
 facts as (select lower(trim(x)) term from unnest(string_to_array(actual,',')) x where trim(x)<>'')
 select case when exists(table terms) and exists(table facts)
 then exists(select from terms join facts using(term)) end
$$;

create function alignment(p jsonb, skills text, industry text, j jsonb) returns jsonb
language sql immutable as $$
 with criteria(label,weight,matched) as (values
 ('Title',30,overlap_terms(p->>'titles',j->>'title')),
 ('Technology',20,overlap_terms(concat_ws(',',skills,p->>'technologies'),j->>'technologies')),
 ('Industry',10,overlap_terms(p->>'industries',industry)),
 ('Employment',10,overlap_terms(p->>'types',j->>'employment')),
 ('Location',10,overlap_terms(p->>'locations',j->>'location')),
 ('Workplace',10,overlap_terms(nullif(p->>'mode','ANY'),j->>'workplace')),
 ('Annual compensation',10,case when p->>'currency'=j->>'currency' then
 case when (j->>'minimum')::bigint >= (p->>'salary')::bigint then true
 when (j->>'maximum')::bigint < (p->>'salary')::bigint then false end end))
 select jsonb_build_object('score',coalesce(sum(weight) filter(where matched),0),
 'known',coalesce(sum(weight) filter(where matched is not null),0),
 'criteria',jsonb_agg(jsonb_build_object('label',label,'weight',weight,'matched',matched) order by weight desc,label)) from criteria
$$;
