update storage.buckets set allowed_mime_types = array_append(allowed_mime_types, 'audio/mp4')
where id = 'sychat-media' and allowed_mime_types is not null and not ('audio/mp4' = any(allowed_mime_types));
