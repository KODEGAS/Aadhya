\getenv iam_password IAM_DB_PASSWORD
\getenv clinical_password CLINICAL_DB_PASSWORD
\getenv care_ops_password CARE_OPS_DB_PASSWORD
\getenv event_password EVENT_DB_PASSWORD

CREATE ROLE adhya_iam LOGIN PASSWORD :'iam_password';
CREATE DATABASE adhya_iam OWNER adhya_iam;

CREATE ROLE adhya_clinical LOGIN PASSWORD :'clinical_password';
CREATE DATABASE adhya_clinical OWNER adhya_clinical;

CREATE ROLE adhya_care_ops LOGIN PASSWORD :'care_ops_password';
CREATE DATABASE adhya_care_ops OWNER adhya_care_ops;

CREATE ROLE adhya_events LOGIN PASSWORD :'event_password';
CREATE DATABASE adhya_events OWNER adhya_events;
