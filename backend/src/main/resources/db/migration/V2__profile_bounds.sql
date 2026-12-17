alter table profiles add constraint profile_bounds check (
  length(body->>'firstName') <= 100 and length(body->>'lastName') <= 100
  and coalesce(jsonb_typeof(body->'years'),'')='number'
);
alter table preferences add constraint preference_bounds check (
  length(body->>'titles') <= 500 and jsonb_typeof(body)='object'
);
alter table contacts add constraint email_shape check (
  email is null or position('@' in email)>1
);
