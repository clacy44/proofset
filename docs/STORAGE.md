# Storage

Amazon S3 when a bucket is named, otherwise a local folder. Set in the `.env` of the data folder (or the environment):

```
S3_BUCKET=example-proofset-bucket
S3_PREFIX=proofset
```

- `S3_PREFIX` is optional, default `proofset`.
- Region and sign-in come from the AWS SDK, not `.env`: set `AWS_REGION` (or a region in `~/.aws/config`) and run `aws login` first (`src/main/kotlin/pipeline/storage/impl/S3ObjectStore.kt`).
- The bucket must exist. The account needs to list it and read, write and delete objects under the prefix.

## With a bucket

- S3 is written first, the local copy second. The working copy `workspace-s3\<bucket>\<prefix>` in the data folder is leveled with the bucket at every start (`src/main/kotlin/studio/workspace/BucketSync.kt`, `src/main/kotlin/studio/workspace/WorkspaceMirror.kt`).
- When the bucket cannot be used, the app stops and the window says why; it never falls back to a folder:
  - "There is no valid AWS sign-in: it is missing or it has expired. Sign in again (run aws login) and try again."
  - "No AWS region is set. Set the AWS_REGION environment variable, or set a region in ~/.aws/config."
  - "The bucket ... was not found."
  - "AWS cannot be reached."
  - "AWS did not allow this."
- A bucket with objects but no `workspace.json` is refused: the first start writes that file last, so it is an unfinished first start and nothing is seeded into it. The message offers another `S3_PREFIX` or removing the objects (`src/main/kotlin/studio/workspace/BucketSync.kt` : `unfinishedFirstStart`).
- Each S3 call gets 10 seconds per try, 30 in all.

## Without a bucket

The `workspace` folder in the data folder is the record; the page says so. Key layout: [ARCHITECTURE.md](ARCHITECTURE.md#what-is-stored-where).
