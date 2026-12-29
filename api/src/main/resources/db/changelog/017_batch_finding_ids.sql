-- The API reserves ids in blocks so a scan can insert its findings in batches.
ALTER SEQUENCE vulnerabilities_id_seq INCREMENT BY 100;
ALTER SEQUENCE vulnerability_instances_id_seq INCREMENT BY 100;
